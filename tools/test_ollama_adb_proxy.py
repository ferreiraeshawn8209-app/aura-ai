"""Regression coverage for phone-to-PC Ollama streaming delays."""

from __future__ import annotations

import socket
import threading
import time
import unittest

from ollama_adb_proxy import relay


class OllamaAdbProxyTest(unittest.TestCase):
    def test_upstream_response_can_take_longer_than_connect_timeout(self) -> None:
        upstream_listener = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        upstream_listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        upstream_listener.bind(("127.0.0.1", 0))
        upstream_listener.listen(1)
        upstream_port = upstream_listener.getsockname()[1]
        response = b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK"

        def delayed_upstream() -> None:
            try:
                connection, _ = upstream_listener.accept()
                with connection:
                    connection.recv(4096)
                    time.sleep(5.25)
                    connection.sendall(response)
            finally:
                upstream_listener.close()

        server_thread = threading.Thread(target=delayed_upstream, daemon=True)
        server_thread.start()
        phone_socket, relay_socket = socket.socketpair()
        relay_thread = threading.Thread(
            target=relay,
            args=(relay_socket, "127.0.0.1", upstream_port),
            daemon=True,
        )
        relay_thread.start()

        received = bytearray()
        with phone_socket:
            phone_socket.settimeout(10)
            phone_socket.sendall(b"GET /api/chat HTTP/1.1\r\nHost: localhost\r\n\r\n")
            phone_socket.shutdown(socket.SHUT_WR)
            while chunk := phone_socket.recv(4096):
                received.extend(chunk)

        relay_thread.join(timeout=2)
        server_thread.join(timeout=2)
        self.assertIn(b"200 OK", received)
        self.assertTrue(received.endswith(b"OK"))


if __name__ == "__main__":
    unittest.main()
