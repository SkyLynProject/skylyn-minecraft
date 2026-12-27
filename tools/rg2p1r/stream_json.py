"""Bounded read-only streaming decoder for jfr print --json recording.events."""
from __future__ import annotations
import codecs
import hashlib
import json

CHUNK = 1 << 20
MAX_EVENT = 32 << 20  # chars, including one bounded input chunk of look-ahead

def fail_constant(value):
    raise ValueError("non-finite JSON: " + value)

class RecordingStream:
    """Exact byte digest while decoding one event at a time. No whole-file JSON load.

    Strictly accepts the enclosing format produced by the P1 jfr print command.
    Unknown envelope/trailing data or oversize event fails closed.
    """
    def __init__(self, raw, chunk=CHUNK, cap=MAX_EVENT):
        if not 0 < chunk <= cap:
            raise ValueError("invalid stream bounds")
        self.raw, self.chunk, self.cap = raw, chunk, cap
        self.buf, self.pos, self.eof = "", 0, False
        self.reader = codecs.getincrementaldecoder("utf-8-sig")("strict")
        self.decoder = json.JSONDecoder(parse_constant=fail_constant)
        self.hash, self.size, self.events = hashlib.sha256(), 0, 0
        self.complete = False

    def fill(self):
        if self.eof:
            return False
        self.buf = self.buf[self.pos:]
        self.pos = 0
        if len(self.buf) >= self.cap:
            raise ValueError("JSON value exceeds stream cap")
        data = self.raw.read(self.chunk)
        self.hash.update(data)
        self.size += len(data)
        self.eof = not data
        self.buf += self.reader.decode(data, final=self.eof)
        if len(self.buf) > self.cap:
            raise ValueError("JSON value exceeds stream cap")
        return bool(data)

    def ws(self):
        while True:
            while self.pos < len(self.buf) and self.buf[self.pos] in " \t\r\n":
                self.pos += 1
            if self.pos < len(self.buf) or self.eof:
                return
            self.fill()

    def peek(self):
        self.ws()
        return self.buf[self.pos:self.pos + 1]

    def token(self, expected):
        if self.peek() != expected:
            raise ValueError("unexpected recording JSON envelope; expected " + expected)
        self.pos += 1

    def value(self):
        self.ws()
        while True:
            try:
                obj, end = self.decoder.raw_decode(self.buf, self.pos)
            except json.JSONDecodeError as err:
                if self.eof:
                    raise ValueError("invalid or incomplete recording JSON") from err
                self.fill()
                continue
            self.pos = end
            return obj

    def key(self, expected):
        if self.value() != expected:
            raise ValueError("unexpected recording JSON key: " + expected)
        self.token(":")

    def __iter__(self):
        if self.complete or self.size:
            raise ValueError("recording stream is single-use")
        self.token("{")
        self.key("recording")
        self.token("{")
        self.key("events")
        self.token("[")
        if self.peek() != "]":
            while True:
                if self.peek() != "{":
                    raise ValueError("recording event must be object")
                event = self.value()
                if not isinstance(event, dict):
                    raise ValueError("recording event must be object")
                self.events += 1
                yield event
                if self.peek() == "]":
                    break
                self.token(",")
        self.token("]")
        self.token("}")
        self.token("}")
        if self.peek():
            raise ValueError("trailing recording JSON")
        self.complete = True

    def identity(self):
        if not self.complete:
            raise ValueError("recording stream not fully consumed")
        return {"bytes": self.size, "sha256": self.hash.hexdigest(), "events": self.events}
