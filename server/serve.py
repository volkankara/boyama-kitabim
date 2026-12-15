"""Private HTTPS endpoint. Request bodies, portraits and PNGs stay in memory."""
import argparse
import asyncio
import hmac
import ipaddress
import logging
import socket
import ssl
from contextlib import suppress
from email import policy
from email.parser import BytesParser
from pathlib import Path

import psutil
from aiohttp import web
from zeroconf import IPVersion, ServiceInfo
from zeroconf.asyncio import AsyncZeroconf

from engine import DrawingEngine, InvalidPhoto, NoPerson
from openai_engine import OpenAIEngine, TimedOut, Unavailable

PORT = 18443
LIMIT = 4 * 1024 * 1024
PRIVATE = tuple(ipaddress.ip_network(n) for n in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16"))


def current_lan():
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as probe:
            # Selecting the default interface with UDP connect does not transmit any data.
            probe.connect(("192.0.2.1", 9))
            address = ipaddress.ip_address(probe.getsockname()[0])
        if any(address in n for n in PRIVATE):
            for entries in psutil.net_if_addrs().values():
                for entry in entries:
                    if entry.family == socket.AF_INET and entry.address == str(address) and entry.netmask:
                        return ipaddress.ip_interface(f"{address}/{entry.netmask}")
    except OSError:
        pass
    return None


class LocalNetwork:
    def __init__(self, hostname):
        self.hostname = hostname
        self.interface = current_lan()

    def allows(self, raw_address):
        address = ipaddress.ip_address(raw_address)
        return address.is_loopback or (self.interface is not None and address in self.interface.network)

    async def advertise(self):
        published, dns = None, None
        try:
            while True:
                self.interface = current_lan()
                address = self.interface.ip if self.interface else None
                if address != published:
                    if dns:
                        await dns.async_close()
                        dns = None
                    published = None
                    if address:
                        try:
                            dns = AsyncZeroconf(interfaces=[str(address)], ip_version=IPVersion.V4Only)
                            service = "_boyama._tcp.local."
                            info = ServiceInfo(service, f"{self.hostname.split('.')[0]}.{service}",
                                               addresses=[address.packed], port=PORT, server=self.hostname + ".")
                            await dns.async_register_service(info)
                            published = address
                        except Exception as exc:
                            logging.warning("mDNS unavailable: %s", type(exc).__name__)
                            if dns:
                                await dns.async_close()
                                dns = None
                await asyncio.sleep(20)
        finally:
            if dns:
                await dns.async_close()


def read_form(content_type: str, body: bytes) -> tuple[bytes, str]:
    if len(content_type) > 512 or "\r" in content_type or "\n" in content_type:
        raise InvalidPhoto()
    message = BytesParser(policy=policy.default).parsebytes(
        b"Content-Type: " + content_type.encode("ascii") + b"\r\n\r\n" + body)
    if message.defects or message.get_content_type() != "multipart/form-data":
        raise InvalidPhoto()
    parts = list(message.iter_parts())
    if len(parts) > 4:
        raise InvalidPhoto()
    photos = [p for p in parts if p.get_param("name", header="content-disposition") == "photo"]
    if len(photos) != 1 or photos[0].get_content_type() != "image/jpeg" or photos[0].is_multipart():
        raise InvalidPhoto()
    photo = photos[0].get_payload(decode=True)
    if not photo or not photo.startswith(b"\xff\xd8"):
        raise InvalidPhoto()
    prompts = [p for p in parts if p.get_param("name", header="content-disposition") == "prompt"]
    prompt = prompts[0].get_content() if len(prompts) == 1 and prompts[0].get_content_type() == "text/plain" else ""
    return photo, prompt[:4000]


def make_app(engine, network, token=None, slots=1):
    """Without a network every address is served, and each conversion needs the app's access token."""
    slot = asyncio.Semaphore(slots)

    @web.middleware
    async def private_access(request, handler):
        if network and (not request.remote or not network.allows(request.remote)):
            return web.Response(status=403)
        response = await handler(request)
        response.headers["Cache-Control"] = "no-store"
        return response

    async def convert(request):
        if token and not hmac.compare_digest(request.headers.get("Authorization", "").encode(),
                                             b"Bearer " + token.encode()):
            return web.json_response({"error": "unauthorized"}, status=401)
        if slot.locked():
            return web.json_response({"error": "busy"}, status=429, headers={"Retry-After": "2"})
        if request.content_type != "multipart/form-data":
            return web.json_response({"error": "multipart_required"}, status=415)
        async with slot:
            try:
                body = await asyncio.wait_for(request.read(), timeout=12)
                jpeg, prompt = read_form(request.headers["Content-Type"], body)
                png = await asyncio.to_thread(engine.render, jpeg, prompt)
            except TimeoutError:
                return web.json_response({"error": "upload_timeout"}, status=408)
            except (InvalidPhoto, UnicodeError):
                return web.json_response({"error": "invalid_photo"}, status=400)
            except NoPerson:
                return web.json_response({"error": "person_not_found"}, status=422)
            except TimedOut:
                return web.json_response({"error": "drawing_timeout"}, status=504)
            except Unavailable:
                return web.json_response({"error": "drawing_unavailable"}, status=502)
            return web.Response(body=png, content_type="image/png")

    async def health(_request):
        return web.json_response({"status": "ready", "model": engine.model, "version": 1})

    app = web.Application(client_max_size=LIMIT, middlewares=[private_access])
    app.router.add_get("/health", health)
    app.router.add_post("/v1/convert", convert)
    return app


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--home", type=Path, required=True)
    parser.add_argument("--public", action="store_true", help="Serve the internet instead of the local network.")
    options = parser.parse_args()
    home = options.home
    identity = home / "identity"
    key = home / "openai.key"
    # OpenAI draws when its key is installed; otherwise the models on this computer do.
    engine = OpenAIEngine(key.read_text().strip()) if key.is_file() else DrawingEngine(home / "models")
    slots = 4 if key.is_file() else 1
    if options.public:
        app = make_app(engine, None, (identity / "token").read_text().strip(), slots)
    else:
        network = LocalNetwork((identity / "hostname").read_text().strip())
        app = make_app(engine, network, slots=slots)

        async def discovery(_app):
            worker = asyncio.create_task(network.advertise())
            try:
                yield
            finally:
                worker.cancel()
                with suppress(asyncio.CancelledError):
                    await worker

        app.cleanup_ctx.append(discovery)
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(identity / "server.pem", identity / "server-key.pem")
    web.run_app(app, host="0.0.0.0", port=PORT, ssl_context=tls, access_log=None, print=None)


if __name__ == "__main__":
    main()
