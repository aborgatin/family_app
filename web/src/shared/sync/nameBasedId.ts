/**
 * A name-based id: the UUID v5 (RFC 9562) of `name` in `namespace` (a UUID), the same on every
 * device. A row that may only exist once per something (an Area rating per Life area and month)
 * takes it as its id, so two devices writing it offline write one row (sync.md "Syncable tables").
 */
export function nameBasedId(namespace: string, name: string): string {
  const namespaceBytes = (namespace.replaceAll('-', '').match(/../g) ?? []).map((hex) =>
    parseInt(hex, 16),
  );
  const hash = sha1(new Uint8Array([...namespaceBytes, ...new TextEncoder().encode(name)]));
  const id = new DataView(hash.buffer, 0, 16);
  id.setUint8(6, (id.getUint8(6) & 0x0f) | 0x50); // version 5
  id.setUint8(8, (id.getUint8(8) & 0x3f) | 0x80); // the RFC variant
  const hex = Array.from(new Uint8Array(hash.buffer, 0, 16), (byte) =>
    byte.toString(16).padStart(2, '0'),
  ).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

/** SHA-1 (RFC 3174) of `message`: synchronous, and without Web Crypto, which needs HTTPS. */
function sha1(message: Uint8Array): Uint8Array {
  const padded = new Uint8Array(Math.ceil((message.length + 9) / 64) * 64);
  padded.set(message);
  padded.set([0x80], message.length);
  const view = new DataView(padded.buffer);
  view.setUint32(padded.length - 8, Math.floor(message.length / 0x20000000));
  view.setUint32(padded.length - 4, (message.length * 8) >>> 0);
  const h: [number, number, number, number, number] = [
    0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476, 0xc3d2e1f0,
  ];
  const w = new Uint32Array(80);
  const word = (t: number) => w[t] ?? 0;
  for (let block = 0; block < padded.length; block += 64) {
    for (let t = 0; t < 80; t++) {
      w[t] =
        t < 16
          ? view.getUint32(block + t * 4)
          : rotl(word(t - 3) ^ word(t - 8) ^ word(t - 14) ^ word(t - 16), 1);
    }
    let [a, b, c, d, e] = h;
    for (let t = 0; t < 80; t++) {
      const [f, k] =
        t < 20
          ? [(b & c) | (~b & d), 0x5a827999]
          : t < 40
            ? [b ^ c ^ d, 0x6ed9eba1]
            : t < 60
              ? [(b & c) | (b & d) | (c & d), 0x8f1bbcdc]
              : [b ^ c ^ d, 0xca62c1d6];
      const next = (rotl(a, 5) + f + e + k + word(t)) >>> 0;
      e = d;
      d = c;
      c = rotl(b, 30);
      b = a;
      a = next;
    }
    h[0] = (h[0] + a) >>> 0;
    h[1] = (h[1] + b) >>> 0;
    h[2] = (h[2] + c) >>> 0;
    h[3] = (h[3] + d) >>> 0;
    h[4] = (h[4] + e) >>> 0;
  }
  const digest = new DataView(new ArrayBuffer(20));
  h.forEach((value, index) => {
    digest.setUint32(index * 4, value);
  });
  return new Uint8Array(digest.buffer);
}

function rotl(value: number, bits: number): number {
  return ((value << bits) | (value >>> (32 - bits))) >>> 0;
}
