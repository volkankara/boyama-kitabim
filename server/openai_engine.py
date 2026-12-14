"""Draws the colouring page with OpenAI's image model. Photos and drawings stay in memory."""
import base64
from datetime import date
from io import BytesIO
import json
import logging
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from PIL import Image, ImageOps

from engine import decode_photo

URL = "https://api.openai.com/v1/images/edits"
MODEL = "gpt-image-2.6-sunburst"
TIMEOUT = 100
# The app's access token ships inside the app, so the bill is capped here as well.
DAILY_LIMIT = 300
# The style lives here, not in the apps, so that it changes for every installed app at once.
PROMPT = """Turn this photo into a coloring book page for children.

Draw what the photo actually shows. Keep the same main subject, the same number of people, animals and objects, and their poses and arrangement. Never add a person, an animal or an object that is not in the photo.

If the photo shows a person, draw them as a friendly, simplified cartoon character with a slightly larger head and eyes, keeping their recognizable features: hairstyle, face shape, clothing and pose. Draw glasses, hats or beards only when the photo shows them.
If the photo shows an animal, an object or a scene, draw that same subject in the same simplified style. An object stays an object: never give it a face, eyes, arms or legs, and never turn it into a character or a person.

Line art rules:
- Pure black outlines on a pure white background, nothing else
- Thick, clean, uniform lines; every shape fully closed with no gaps
- No color, no gray, no shading, no hatching, no gradients, no textures
- Large, simple areas that are easy to fill; avoid tiny details
- Remove the original background, or replace it with 2-3 very simple shapes
- Whole subject centered, with a white margin around it
- Portrait orientation
- No text, no watermark, no frame"""


class Unavailable(Exception):
    pass


class TimedOut(Unavailable):
    pass


class OpenAIEngine:
    model = MODEL

    def __init__(self, key: str):
        self.key = key
        self.day, self.used = date.today(), 0

    def render(self, jpeg: bytes) -> bytes:
        upright = BytesIO()
        Image.fromarray(decode_photo(jpeg)).save(upright, format="JPEG", quality=90)
        if self.day != date.today():
            self.day, self.used = date.today(), 0
        if self.used >= DAILY_LIMIT:
            logging.warning("Daily drawing limit reached")
            raise Unavailable()
        self.used += 1
        photo = "data:image/jpeg;base64," + base64.b64encode(upright.getvalue()).decode("ascii")
        body = {"model": MODEL, "prompt": PROMPT, "images": [{"image_url": photo}], "size": "1024x1536",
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
