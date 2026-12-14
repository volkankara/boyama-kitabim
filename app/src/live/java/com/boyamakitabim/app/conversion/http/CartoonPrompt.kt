package com.boyamakitabim.app.conversion

// Sunucu kendi tarifini kullanır (server/openai_engine.py); bu metin onunla aynı tutulur.
internal const val CARTOON_PROMPT = """Turn this photo into a coloring book page for children.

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
