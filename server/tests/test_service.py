import asyncio
from io import BytesIO
import os
from pathlib import Path
import sys
import base64
import json
import threading
import unittest
from unittest import mock
from urllib.error import HTTPError

from aiohttp import FormData
from aiohttp.test_utils import TestClient, TestServer
import cv2
import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from engine import DrawingEngine
from openai_engine import PROMPT, OpenAIEngine
from serve import LIMIT, LocalNetwork, make_app

FIXTURES = Path(__file__).parent / "fixtures"


def form(photo, name="photo"):
    data = FormData()
    data.add_field(name, BytesIO(photo), filename="photo.jpg", content_type="image/jpeg")
    data.add_field("prompt", "Generate a coloring page.")
    return data


class ServiceTest(unittest.IsolatedAsyncioTestCase):
    @classmethod
    def setUpClass(cls):
        default = Path(os.environ["LOCALAPPDATA"]) / "BoyamaKitabim/Server/models"
        cls.engine = DrawingEngine(Path(os.environ.get("BOYAMA_MODEL_DIR", default)))

    async def asyncSetUp(self):
        self.client = TestClient(TestServer(make_app(self.engine, LocalNetwork("boyama-test.local"))))
        await self.client.start_server()
        self.addAsyncCleanup(self.client.close)

    async def test_real_photos_produce_distinct_fillable_binary_pages(self):
        pages = []
        for fixture in ["astronaut.jpg", "grace-hopper.jpg"]:
            response = await self.client.post("/v1/convert", data=form((FIXTURES / fixture).read_bytes()))
            self.assertEqual(response.status, 200)
            self.assertEqual(response.content_type, "image/png")
            self.assertEqual(response.headers["Cache-Control"], "no-store")
            with Image.open(BytesIO(await response.read())) as page:
                self.assertEqual(page.size, (768, 1024))
                pixels = np.array(page.convert("L"))
            self.assertEqual(set(np.unique(pixels)), {0, 255})
            self.assertTrue(np.all(pixels[:10] == 255) and np.all(pixels[-10:] == 255))
            self.assertTrue(np.all(pixels[:, :10] == 255) and np.all(pixels[:, -10:] == 255))
            _, _, regions, _ = cv2.connectedComponentsWithStats((pixels == 255).astype(np.uint8), connectivity=4)
            self.assertGreater(sum(regions[1:, cv2.CC_STAT_AREA] > 100), 5)
            pages.append(pixels)
        self.assertGreater(np.count_nonzero(pages[0] != pages[1]), 20_000)

    async def test_unreadable_missing_and_oversized_content(self):
        for payload in (form(b"broken"), form(b"\xff\xd8broken"), form(b"\xff\xd8broken", "other")):
            response = await self.client.post("/v1/convert", data=payload)
            self.assertEqual(response.status, 400)
        response = await self.client.post("/v1/convert", data=form(b"x" * LIMIT))
        self.assertEqual(response.status, 413)

    async def test_frame_without_a_person_returns_a_specific_error(self):
        empty = BytesIO()
        Image.new("RGB", (80, 100), "white").save(empty, "JPEG")
        response = await self.client.post("/v1/convert", data=form(empty.getvalue()))
        self.assertEqual(response.status, 422)
        self.assertEqual((await response.json())["error"], "person_not_found")

    async def test_two_requests_never_share_the_inference_buffers(self):
        started, release = threading.Event(), threading.Event()
        class HeldEngine:
            def render(self, _photo):
                started.set()
                release.wait(timeout=8)
                return b"complete"
        other = TestClient(TestServer(make_app(HeldEngine(), LocalNetwork("boyama-test.local"))))
        async with other:
            photo = (FIXTURES / "astronaut.jpg").read_bytes()
            first = asyncio.create_task(other.post("/v1/convert", data=form(photo)))
            try:
                self.assertTrue(await asyncio.to_thread(started.wait, 5))
                second = await other.post("/v1/convert", data=form(photo))
                self.assertEqual(second.status, 429)
            finally:
                release.set()
                self.assertEqual((await first).status, 200)

    async def test_public_server_converts_only_with_the_app_token(self):
        class Fixed:
            def render(self, _photo):
                return b"complete"
        public = TestClient(TestServer(make_app(Fixed(), None, "app-token")))
        async with public:
            photo = (FIXTURES / "astronaut.jpg").read_bytes()
            for headers in ({}, {"Authorization": "Bearer other"}):
                self.assertEqual((await public.post("/v1/convert", data=form(photo), headers=headers)).status, 401)
            allowed = await public.post("/v1/convert", data=form(photo), headers={"Authorization": "Bearer app-token"})
            self.assertEqual(allowed.status, 200)

    async def test_openai_drawing_becomes_a_binary_page_and_refusals_are_reported(self):
        gray = BytesIO()
        Image.linear_gradient("L").resize((1024, 1536)).save(gray, "PNG")
        answer = BytesIO(json.dumps({"data": [{"b64_json": base64.b64encode(gray.getvalue()).decode()}]}).encode())
        refusal = HTTPError("https://api.openai.com", 400, "Bad Request", {}, BytesIO(b'{"error":{}}'))
        engine = OpenAIEngine("test-key")
        client = TestClient(TestServer(make_app(engine, LocalNetwork("boyama-test.local"))))
        async with client:
            photo = (FIXTURES / "astronaut.jpg").read_bytes()
            with mock.patch("openai_engine.urlopen", side_effect=[answer, refusal]) as openai:
                response = await client.post("/v1/convert", data=form(photo))
                self.assertEqual(response.status, 200)
                with Image.open(BytesIO(await response.read())) as page:
                    self.assertEqual((page.size, page.mode), ((768, 1024), "1"))
                    self.assertEqual(len(page.getcolors()), 2)
                self.assertEqual((await client.post("/v1/convert", data=form(photo))).status, 502)
            sent = openai.call_args_list[0].args[0]
            self.assertEqual(sent.get_header("Authorization"), "Bearer test-key")
            body = json.loads(sent.data)
            # The server draws in its own style whatever prompt an app sends.
            self.assertEqual(body["prompt"], PROMPT)
            self.assertTrue(body["images"][0]["image_url"].startswith("data:image/jpeg;base64,/9j/"))
