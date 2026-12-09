"""Disposable loopback-only outer TLS terminator; leaves inner TLS bytes untouched."""
import asyncio
import os
from pathlib import Path
import ssl
import sys

async def copy(reader, writer):
    while data := await reader.read(16384):
        writer.write(data)
        await writer.drain()

async def relay(reader, writer):
    upstream = None
    tasks = []
    try:
        incoming, upstream = await asyncio.open_connection("127.0.0.1", 8123)
        tasks = [asyncio.create_task(copy(reader, upstream)), asyncio.create_task(copy(incoming, writer))]
        await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
    except (OSError, asyncio.CancelledError):
        pass
    finally:
        for task in tasks:
            task.cancel()
        if tasks:
            await asyncio.gather(*tasks, return_exceptions=True)
        for stream in (upstream, writer):
            if stream is not None:
                stream.close()
                try:
                    await stream.wait_closed()
                except OSError:
                    pass

async def refused(reader, writer):
    try:
        await asyncio.wait_for(reader.readuntil(b"\r\n\r\n"), 3)
        writer.write(b"HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        await writer.drain()
    except (OSError, asyncio.TimeoutError, asyncio.IncompleteReadError):
        pass
    finally:
        writer.close()

async def main():
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise RuntimeError("CI only")
    folder = Path(sys.argv[1])
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(folder / "leaf.pem", folder / "leaf.key")
    async with await asyncio.start_server(relay, "127.0.0.1", 8443, ssl=tls) as wss, await asyncio.start_server(refused, "127.0.0.1", 8444) as http:
        await asyncio.gather(wss.serve_forever(), http.serve_forever())

if __name__ == "__main__":
    asyncio.run(main())
