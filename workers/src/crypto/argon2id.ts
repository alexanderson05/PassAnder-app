// Pure TypeScript RFC 9106 Argon2id + RFC 7693 Blake2b implementation
// Runs identically in Cloudflare Workers V8 and Node 22 without native bindings.

const MASK64 = 0xffffffffffffffffn;
const MASK32 = 0xffffffffn;

const BLAKE2B_IV = [
  0x6a09e667f3bcc908n,
  0xbb67ae8584caa73bn,
  0x3c6ef372fe94f82bn,
  0xa54ff53a5f1d36f1n,
  0x510e527fade682d1n,
  0x9b05688c2b3e6c1fn,
  0x1f83d9abfb41bd6bn,
  0x5be0cd19137e2179n,
];

const SIGMA = [
  [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15],
  [14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3],
  [11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4],
  [7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8],
  [9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13],
  [2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9],
  [12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11],
  [13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10],
  [6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5],
  [10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0],
  [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15],
  [14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3],
];

function rotr64(x: bigint, n: bigint): bigint {
  return ((x >> n) | (x << (64n - n))) & MASK64;
}

function blake2bG(
  v: bigint[],
  a: number,
  b: number,
  c: number,
  d: number,
  x: bigint,
  y: bigint
): void {
  v[a] = (v[a] + v[b] + x) & MASK64;
  v[d] = rotr64(v[d] ^ v[a], 32n);
  v[c] = (v[c] + v[d]) & MASK64;
  v[b] = rotr64(v[b] ^ v[c], 24n);
  v[a] = (v[a] + v[b] + y) & MASK64;
  v[d] = rotr64(v[d] ^ v[a], 16n);
  v[c] = (v[c] + v[d]) & MASK64;
  v[b] = rotr64(v[b] ^ v[c], 63n);
}

function readLe64(buf: Uint8Array, offset: number): bigint {
  let val = 0n;
  for (let i = 0; i < 8; i++) {
    val |= BigInt(buf[offset + i] ?? 0) << BigInt(i * 8);
  }
  return val;
}

function writeLe64(buf: Uint8Array, offset: number, val: bigint): void {
  for (let i = 0; i < 8; i++) {
    buf[offset + i] = Number((val >> BigInt(i * 8)) & 0xffn);
  }
}

export function blake2b(input: Uint8Array, outLen = 64): Uint8Array {
  const h = [...BLAKE2B_IV];
  h[0] ^= 0x01010000n ^ BigInt(outLen);

  const block = new Uint8Array(128);
  const m = new Array<bigint>(16).fill(0n);
  const v = new Array<bigint>(16).fill(0n);

  let pos = 0;
  const len = input.length;

  const compress = (chunk: Uint8Array, t: bigint, isLast: boolean) => {
    for (let i = 0; i < 16; i++) {
      m[i] = readLe64(chunk, i * 8);
    }
    for (let i = 0; i < 8; i++) {
      v[i] = h[i];
      v[i + 8] = BLAKE2B_IV[i];
    }
    v[12] ^= t & MASK64;
    v[13] ^= t >> 64n;
    if (isLast) v[14] ^= MASK64;

    for (let r = 0; r < 12; r++) {
      const s = SIGMA[r];
      blake2bG(v, 0, 4, 8, 12, m[s[0]], m[s[1]]);
      blake2bG(v, 1, 5, 9, 13, m[s[2]], m[s[3]]);
      blake2bG(v, 2, 6, 10, 14, m[s[4]], m[s[5]]);
      blake2bG(v, 3, 7, 11, 15, m[s[6]], m[s[7]]);
      blake2bG(v, 0, 5, 10, 15, m[s[8]], m[s[9]]);
      blake2bG(v, 1, 6, 11, 12, m[s[10]], m[s[11]]);
      blake2bG(v, 2, 7, 8, 13, m[s[12]], m[s[13]]);
      blake2bG(v, 3, 4, 9, 14, m[s[14]], m[s[15]]);
    }

    for (let i = 0; i < 8; i++) {
      h[i] = (h[i] ^ v[i] ^ v[i + 8]) & MASK64;
    }
  };

  if (len === 0) {
    compress(block, 0n, true);
  } else {
    while (pos + 128 < len) {
      compress(input.subarray(pos, pos + 128), BigInt(pos + 128), false);
      pos += 128;
    }
    block.fill(0);
    block.set(input.subarray(pos));
    compress(block, BigInt(len), true);
  }

  const out = new Uint8Array(outLen);
  const fullWords = Math.floor(outLen / 8);
  for (let i = 0; i < fullWords; i++) {
    writeLe64(out, i * 8, h[i]);
  }
  const rem = outLen % 8;
  if (rem > 0) {
    const tmp = new Uint8Array(8);
    writeLe64(tmp, 0, h[fullWords]);
    out.set(tmp.subarray(0, rem), fullWords * 8);
  }
  return out;
}

function le32(n: number): Uint8Array {
  const b = new Uint8Array(4);
  b[0] = n & 0xff;
  b[1] = (n >>> 8) & 0xff;
  b[2] = (n >>> 16) & 0xff;
  b[3] = (n >>> 24) & 0xff;
  return b;
}

function concatBytes(...arrays: Uint8Array[]): Uint8Array {
  const total = arrays.reduce((acc, a) => acc + a.length, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const a of arrays) {
    out.set(a, offset);
    offset += a.length;
  }
  return out;
}

function blake2bLong(input: Uint8Array, outLen: number): Uint8Array {
  const prefixed = concatBytes(le32(outLen), input);
  if (outLen <= 64) {
    return blake2b(prefixed, outLen);
  }
  const out = new Uint8Array(outLen);
  let v = blake2b(prefixed, 64);
  out.set(v.subarray(0, 32), 0);
  let pos = 32;
  while (outLen - pos > 64) {
    v = blake2b(v, 64);
    out.set(v.subarray(0, 32), pos);
    pos += 32;
  }
  const tail = blake2b(v, outLen - pos);
  out.set(tail, pos);
  return out;
}

function fBlaMka(x: bigint, y: bigint): bigint {
  const xy = (x & MASK32) * (y & MASK32);
  return (x + y + 2n * xy) & MASK64;
}

function gArgon2(v: BigUint64Array, a: number, b: number, c: number, d: number): void {
  v[a] = fBlaMka(v[a], v[b]);
  v[d] = rotr64(v[d] ^ v[a], 32n);
  v[c] = fBlaMka(v[c], v[d]);
  v[b] = rotr64(v[b] ^ v[c], 24n);
  v[a] = fBlaMka(v[a], v[b]);
  v[d] = rotr64(v[d] ^ v[a], 16n);
  v[c] = fBlaMka(v[c], v[d]);
  v[b] = rotr64(v[b] ^ v[c], 63n);
}

function permuteP(v: BigUint64Array): void {
  for (let i = 0; i < 8; i++) {
    const base = i * 16;
    gArgon2(v, base + 0, base + 4, base + 8, base + 12);
    gArgon2(v, base + 1, base + 5, base + 9, base + 13);
    gArgon2(v, base + 2, base + 6, base + 10, base + 14);
    gArgon2(v, base + 3, base + 7, base + 11, base + 15);
    gArgon2(v, base + 0, base + 5, base + 10, base + 15);
    gArgon2(v, base + 1, base + 6, base + 11, base + 12);
    gArgon2(v, base + 2, base + 7, base + 8, base + 13);
    gArgon2(v, base + 3, base + 4, base + 9, base + 14);
  }
  for (let i = 0; i < 8; i++) {
    const c = i * 2;
    gArgon2(v, 0 + c, 32 + c, 64 + c, 96 + c);
    gArgon2(v, 1 + c, 33 + c, 65 + c, 97 + c);
    gArgon2(v, 16 + c, 48 + c, 80 + c, 112 + c);
    gArgon2(v, 17 + c, 49 + c, 81 + c, 113 + c);
    gArgon2(v, 0 + c, 33 + c, 80 + c, 113 + c);
    gArgon2(v, 1 + c, 48 + c, 81 + c, 96 + c);
    gArgon2(v, 16 + c, 49 + c, 64 + c, 97 + c);
    gArgon2(v, 17 + c, 32 + c, 65 + c, 112 + c);
  }
}

function compressBlock(
  x: BigUint64Array,
  y: BigUint64Array,
  out: BigUint64Array,
  xorIntoOut: boolean
): void {
  const r = new BigUint64Array(128);
  const z = new BigUint64Array(128);
  for (let i = 0; i < 128; i++) {
    r[i] = x[i] ^ y[i];
    z[i] = r[i];
  }
  permuteP(z);
  for (let i = 0; i < 128; i++) {
    const val = z[i] ^ r[i];
    out[i] = xorIntoOut ? out[i] ^ val : val;
  }
}

export interface Argon2idOptions {
  memoryKiB: number;
  iterations: number;
  parallelism: number;
  hashLength: number;
  secret?: Uint8Array;
  associatedData?: Uint8Array;
}

export function argon2idHash(
  password: Uint8Array,
  salt: Uint8Array,
  options: Argon2idOptions
): Uint8Array {
  const p = options.parallelism;
  const t = options.iterations;
  const tagLen = options.hashLength;
  const secret = options.secret ?? new Uint8Array(0);
  const ad = options.associatedData ?? new Uint8Array(0);
  const mPrime = Math.max(8 * p, Math.floor(options.memoryKiB / (4 * p)) * 4 * p);
  const q = mPrime / p;
  const segmentLength = q / 4;

  // H_0 (64 bytes)
  const h0Input = concatBytes(
    le32(p),
    le32(tagLen),
    le32(options.memoryKiB),
    le32(t),
    le32(0x13), // Argon2 v1.3
    le32(2), // Argon2id
    le32(password.length),
    password,
    le32(salt.length),
    salt,
    le32(secret.length),
    secret,
    le32(ad.length),
    ad
  );
  const h0 = blake2b(h0Input, 64);

  const memory: BigUint64Array[][] = [];
  for (let lane = 0; lane < p; lane++) {
    const laneBlocks: BigUint64Array[] = [];
    for (let col = 0; col < q; col++) {
      laneBlocks.push(new BigUint64Array(128));
    }
    for (let firstIdx = 0; firstIdx < 2; firstIdx++) {
      const blockBytes = blake2bLong(concatBytes(h0, le32(firstIdx), le32(lane)), 1024);
      for (let w = 0; w < 128; w++) {
        laneBlocks[firstIdx][w] = readLe64(blockBytes, w * 8);
      }
    }
    memory.push(laneBlocks);
  }

  const zeroBlock = new BigUint64Array(128);
  const addressBlock = new BigUint64Array(128);
  const inputBlock = new BigUint64Array(128);

  const nextAddresses = (pass: number, lane: number, slice: number, counter: number) => {
    inputBlock.fill(0n);
    inputBlock[0] = BigInt(pass);
    inputBlock[1] = BigInt(lane);
    inputBlock[2] = BigInt(slice);
    inputBlock[3] = BigInt(mPrime);
    inputBlock[4] = BigInt(t);
    inputBlock[5] = 2n; // Argon2id
    inputBlock[6] = BigInt(counter);
    const tmp = new BigUint64Array(128);
    compressBlock(zeroBlock, inputBlock, tmp, false);
    compressBlock(zeroBlock, tmp, addressBlock, false);
  };

  for (let pass = 0; pass < t; pass++) {
    for (let slice = 0; slice < 4; slice++) {
      for (let lane = 0; lane < p; lane++) {
        const useDataIndependent = pass === 0 && slice < 2;
        let addrCounter = 1;
        if (useDataIndependent) {
          nextAddresses(pass, lane, slice, addrCounter++);
        }

        const startIdx = pass === 0 && slice === 0 ? 2 : 0;
        for (let idx = startIdx; idx < segmentLength; idx++) {
          const curOffset = slice * segmentLength + idx;
          const prevOffset = curOffset === 0 ? q - 1 : curOffset - 1;

          let j1: bigint;
          let j2: bigint;
          if (useDataIndependent) {
            if (idx % 128 === 0 && idx > 0) {
              nextAddresses(pass, lane, slice, addrCounter++);
            }
            const addr = addressBlock[idx % 128];
            j1 = addr & MASK32;
            j2 = (addr >> 32n) & MASK32;
          } else {
            const prevWord = memory[lane][prevOffset][0];
            j1 = prevWord & MASK32;
            j2 = (prevWord >> 32n) & MASK32;
          }

          let refLane = pass === 0 && slice === 0 ? lane : Number(j2 % BigInt(p));
          let refAreaSize: number;
          if (pass === 0) {
            if (slice === 0) {
              refAreaSize = idx - 1;
            } else if (refLane === lane) {
              refAreaSize = slice * segmentLength + idx - 1;
            } else {
              refAreaSize = slice * segmentLength + (idx === 0 ? -1 : 0);
            }
          } else {
            if (refLane === lane) {
              refAreaSize = q - segmentLength + idx - 1;
            } else {
              refAreaSize = q - segmentLength + (idx === 0 ? -1 : 0);
            }
          }

          let relPos = (j1 * j1) >> 32n;
          relPos = BigInt(refAreaSize - 1) - ((BigInt(refAreaSize) * relPos) >> 32n);
          const startPos = pass !== 0 && slice !== 3 ? (slice + 1) * segmentLength : 0;
          const refIndex = (startPos + Number(relPos)) % q;

          compressBlock(
            memory[lane][prevOffset],
            memory[refLane][refIndex],
            memory[lane][curOffset],
            pass !== 0
          );
        }
      }
    }
  }

  const finalBlock = new BigUint64Array(memory[0][q - 1]);
  for (let lane = 1; lane < p; lane++) {
    for (let w = 0; w < 128; w++) {
      finalBlock[w] ^= memory[lane][q - 1][w];
    }
  }

  const finalBytes = new Uint8Array(1024);
  for (let w = 0; w < 128; w++) {
    writeLe64(finalBytes, w * 8, finalBlock[w]);
  }
  return blake2bLong(finalBytes, tagLen);
}

export function constantTimeEqual(a: Uint8Array, b: Uint8Array): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}
