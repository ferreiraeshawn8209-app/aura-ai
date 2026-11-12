"""Forward a loopback-only phone ADB tunnel to the PC's private Ollama address."""

from __future__ import annotations

import argparse
import socket
import threading


def relay(client: socket.socket, target_host: str, target_port: int) -> None:
    try:
        upstream = socket.create_connection((target_host, target_port), timeout=5)
    except OSError as error:
        print(f"upstream connect failed: {error}", flush=True)
        client.close()
        return
    # The timeout above is for establishing the upstream connection only.
    # Ollama may take longer than five seconds to generate its first token, so
    # leave the established relay sockets blocking for the full response.
    client.settimeout(None)
    upstream.settimeout(None)
    print(f"connected a local client to Ollama at {target_host}:{target_port}", flush=True)

    with client, upstream:
        def copy_stream(source: socket.socket, destination: socket.socket, direction: str) -> None:
            try:
                while True:
                    chunk = source.recv(65536)
                    if not chunk:
                        break
                    print(f"forwarded {len(chunk)} bytes {direction}", flush=True)
                    destination.sendall(chunk)
            except (ConnectionError, OSError) as error:
                print(f"relay stopped {direction}: {error}", flush=True)
            finally:
                try:
                    destination.shutdown(socket.SHUT_WR)
                except OSError:
                    pass

        client_to_upstream = threading.Thread(
            target=copy_stream, args=(client, upstream, "phone to Ollama"), daemon=True
        )
        client_to_upstream.start()
        copy_stream(upstream, client, "Ollama to phone")
        client_to_upstream.join(timeout=5)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--listen-host", default="127.0.0.1")
    parser.add_argument("--listen-port", type=int, required=True)
    parser.add_argument("--target-host", required=True)
    parser.add_argument("--target-port", type=int, required=True)
    args = parser.parse_args()

    if args.listen_host != "127.0.0.1":
        raise SystemExit("The Aura ADB bridge must stay bound to PC loopback.")
    if not 1 <= args.listen_port <= 65535 or not 1 <= args.target_port <= 65535:
        raise SystemExit("Ports must be between 1 and 65535.")

    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
        listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        listener.bind((args.listen_host, args.listen_port))
        listener.listen(16)
        while True:
            client, _ = listener.accept()
            threading.Thread(
                target=relay,
                args=(client, args.target_host, args.target_port),
                daemon=True,
            ).start()


if __name__ == "__main__":
    main()
