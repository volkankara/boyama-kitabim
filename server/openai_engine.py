"""Draws the colouring page with OpenAI's image model. Photos and drawings stay in memory."""
import base64
from datetime import date
from io import BytesIO
import json
import logging
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from PIL import Image, ImageOps

from engine import InvalidPhoto, decode_photo

URL = "https://api.openai.com/v1/images/edits"
MODEL = "gpt-image-2.6-sunburst"
TIMEOUT = 100
# The app's access token ships inside the app, so the bill is capped here as well.
DAILY_LIMIT = 300


class Unavailable(Exception):
    pass


class TimedOut(Unavailable):
    pass


class OpenAIEngine:
    model = MODEL

    def __init__(self, key: str):
        self.key = key
        self.day, self.used = date.today(), 0

    def render(self, jpeg: bytes, prompt: str) -> bytes:
        upright = BytesIO()
        Image.fromarray(decode_photo(jpeg)).save(upright, format="JPEG", quality=90)
        if not prompt:
            raise InvalidPhoto()
        if self.day != date.today():
            self.day, self.used = date.today(), 0
        if self.used >= DAILY_LIMIT:
            logging.warning("Daily drawing limit reached")
            raise Unavailable()
        self.used += 1
        photo = "data:image/jpeg;base64," + base64.b64encode(upright.getvalue()).decode("ascii")
        body = {"model": MODEL, "prompt": prompt, "images": [{"image_url": photo}], "size": "1024x1536",
                "quality": "medium", "background": "opaque", "output_format": "png"}
        request = Request(URL, json.dumps(body).encode(), {
            "Authorization": "Bearer " + self.key, "Content-Type": "application/json"})
        try:
            with urlopen(request, timeout=TIMEOUT) as response:
                drawing = base64.b64decode(json.load(response)["data"][0]["b64_json"])
        except HTTPError as error:
            detail = error.read(2000).decode("utf-8", "replace")
            logging.warning("OpenAI answered %s: %s", error.code, detail)
            raise Unavailable() from error
        except TimeoutError as error:
            raise TimedOut() from error
        except URLError as error:
            if isinstance(error.reason, TimeoutError):
                raise TimedOut() from error
            logging.warning("OpenAI unreachable: %s", error.reason)
            raise Unavailable() from error
        except (KeyError, IndexError, ValueError) as error:
            raise Unavailable() from error
        return coloring_page(drawing)


def coloring_page(drawing: bytes) -> bytes:
    """Fits the drawing on the 3:4 page the apps paint on, as pure black lines on white."""
    try:
        with Image.open(BytesIO(drawing)) as image:
            page = ImageOps.pad(image.convert("L"), (768, 1024), Image.Resampling.LANCZOS, color=255)
    except OSError as error:
        raise Unavailable() from error
    output = BytesIO()
    page.point(lambda value: 255 if value >= 160 else 0).convert("1", dither=Image.Dither.NONE).save(output, "PNG")
    return output.getvalue()
