import type { WorkerEnv } from "../types.ts";
import { argon2idHash, constantTimeEqual } from "./argon2id.ts";

const encoder = new TextEncoder();
const decoder = new TextDecoder();

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer;
}

export function toBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

export function fromBase64Url(str: string): Uint8Array {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

export function randomBytes(length: number): Uint8Array {
  const out = new Uint8Array(length);
  crypto.getRandomValues(out);
  return out;
}

export function randomId(prefix: string): string {
  return `${prefix}_${toBase64Url(randomBytes(16))}`;
}

export async function sha256Hex(input: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(input));
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export interface ServerKdfParams {
  algorithm: "Argon2id";
  memoryKiB: number;
  iterations: number;
  parallelism: number;
}

export function defaultServerKdfParams(env: WorkerEnv): ServerKdfParams {
  // Tuned to remain comfortably within Cloudflare Workers CPU budgets while enforcing real Argon2id
  const isTest = env.ENVIRONMENT === "test";
  return {
    algorithm: "Argon2id",
    memoryKiB: isTest ? 512 : 4096,
    iterations: isTest ? 1 : 2,
    parallelism: 1,
  };
}

export function hashAccountVerifier(
  verifier: string,
  saltBytes: Uint8Array,
  params: ServerKdfParams
): string {
  const hash = argon2idHash(encoder.encode(verifier), saltBytes, {
    memoryKiB: params.memoryKiB,
    iterations: params.iterations,
    parallelism: params.parallelism,
    hashLength: 32,
  });
  return toBase64Url(hash);
}

export function verifyAccountVerifier(
  verifier: string,
  saltBase64: string,
  storedHashBase64: string,
  params: ServerKdfParams
): boolean {
  const computed = argon2idHash(encoder.encode(verifier), fromBase64Url(saltBase64), {
    memoryKiB: params.memoryKiB,
    iterations: params.iterations,
    parallelism: params.parallelism,
    hashLength: 32,
  });
  const stored = fromBase64Url(storedHashBase64);
  return constantTimeEqual(computed, stored);
}

// Ephemeral fallback secret for local dev/test only when env bindings are unset
let ephemeralJwtSecret: string | null = null;
let ephemeralTotpSecret: string | null = null;

function isProductionEnv(env: WorkerEnv): boolean {
  return (env.ENVIRONMENT || "").toLowerCase() === "production";
}

function getJwtSecret(env: WorkerEnv): string {
  if (env.JWT_SIGNING_SECRET && env.JWT_SIGNING_SECRET.length >= 32) {
    return env.JWT_SIGNING_SECRET;
  }
  if (isProductionEnv(env)) {
    throw new Error("JWT_SIGNING_SECRET must be configured with >= 32 characters in production");
  }
  if (env.JWT_SIGNING_SECRET && env.JWT_SIGNING_SECRET.length >= 16) {
    return env.JWT_SIGNING_SECRET;
  }
  if (!ephemeralJwtSecret) {
    ephemeralJwtSecret = toBase64Url(randomBytes(32));
  }
  return ephemeralJwtSecret;
}

function getTotpAesKeyMaterial(env: WorkerEnv): string {
  if (env.TOTP_ENCRYPTION_KEY && env.TOTP_ENCRYPTION_KEY.length >= 32) {
    return env.TOTP_ENCRYPTION_KEY;
  }
  if (isProductionEnv(env)) {
    throw new Error("TOTP_ENCRYPTION_KEY must be configured with >= 32 characters in production");
  }
  if (env.TOTP_ENCRYPTION_KEY && env.TOTP_ENCRYPTION_KEY.length >= 16) {
    return env.TOTP_ENCRYPTION_KEY;
  }
  if (!ephemeralTotpSecret) {
    ephemeralTotpSecret = toBase64Url(randomBytes(32));
  }
  return ephemeralTotpSecret;
}

export interface JwtPayload {
  sub: string;
  email: string;
  did: string;
  sid: string;
  iat: number;
  exp: number;
}

export async function signAccessJwt(payload: JwtPayload, env: WorkerEnv): Promise<string> {
  const header = toBase64Url(encoder.encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const body = toBase64Url(encoder.encode(JSON.stringify(payload)));
  const signingInput = `${header}.${body}`;

  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(getJwtSecret(env)),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, encoder.encode(signingInput));
  return `${signingInput}.${toBase64Url(new Uint8Array(sig))}`;
}

export async function verifyAccessJwt(token: string, env: WorkerEnv): Promise<JwtPayload | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [header, body, sig] = parts;
  const signingInput = `${header}.${body}`;

  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(getJwtSecret(env)),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const valid = await crypto.subtle.verify(
    "HMAC",
    key,
    toArrayBuffer(fromBase64Url(sig)),
    toArrayBuffer(encoder.encode(signingInput))
  );
  if (!valid) return null;

  const parsed = JSON.parse(decoder.decode(fromBase64Url(body))) as JwtPayload;
  const nowSec = Math.floor(Date.now() / 1000);
  if (parsed.exp <= nowSec) return null;
  return parsed;
}

async function importTotpWrappingKey(env: WorkerEnv): Promise<CryptoKey> {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(getTotpAesKeyMaterial(env)));
  return crypto.subtle.importKey("raw", digest, { name: "AES-GCM" }, false, [
    "encrypt",
    "decrypt",
  ]);
}

export async function encryptTotpSecret(
  base32Secret: string,
  userId: string,
  env: WorkerEnv
): Promise<string> {
  const key = await importTotpWrappingKey(env);
  const iv = randomBytes(12);
  const ciphertext = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv: toArrayBuffer(iv), additionalData: toArrayBuffer(encoder.encode(`totp:${userId}`)) },
    key,
    toArrayBuffer(encoder.encode(base32Secret))
  );
  return JSON.stringify({
    v: 1,
    iv: toBase64Url(iv),
    ct: toBase64Url(new Uint8Array(ciphertext)),
  });
}

export async function decryptTotpSecret(
  storedJson: string,
  userId: string,
  env: WorkerEnv
): Promise<string> {
  const parsed = JSON.parse(storedJson) as { v: number; iv: string; ct: string };
  const key = await importTotpWrappingKey(env);
  const plaintext = await crypto.subtle.decrypt(
    {
      name: "AES-GCM",
      iv: toArrayBuffer(fromBase64Url(parsed.iv)),
      additionalData: toArrayBuffer(encoder.encode(`totp:${userId}`)),
    },
    key,
    toArrayBuffer(fromBase64Url(parsed.ct))
  );
  return decoder.decode(plaintext);
}

const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

export function generateTotpBase32Secret(byteLen = 20): string {
  const bytes = randomBytes(byteLen);
  let bits = 0;
  let value = 0;
  let output = "";
  for (let i = 0; i < bytes.length; i++) {
    value = (value << 8) | bytes[i];
    bits += 8;
    while (bits >= 5) {
      output += BASE32_ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) {
    output += BASE32_ALPHABET[(value << (5 - bits)) & 31];
  }
  return output;
}

function decodeBase32(input: string): Uint8Array {
  const clean = input.toUpperCase().replace(/[=\s]/g, "");
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const ch of clean) {
    const idx = BASE32_ALPHABET.indexOf(ch);
    if (idx < 0) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return new Uint8Array(out);
}

export async function verifyTotpCode(
  base32Secret: string,
  code: string,
  nowMs = Date.now()
): Promise<boolean> {
  if (!/^\d{6}$/.test(code)) return false;
  const keyBytes = decodeBase32(base32Secret);
  const hmacKey = await crypto.subtle.importKey(
    "raw",
    toArrayBuffer(keyBytes),
    { name: "HMAC", hash: "SHA-1" },
    false,
    ["sign"]
  );

  const currentStep = Math.floor(nowMs / 30000);
  for (const offset of [-1, 0, 1]) {
    const step = currentStep + offset;
    const counter = new Uint8Array(8);
    let tmp = BigInt(step);
    for (let i = 7; i >= 0; i--) {
      counter[i] = Number(tmp & 0xffn);
      tmp >>= 8n;
    }
    const sig = new Uint8Array(await crypto.subtle.sign("HMAC", hmacKey, counter));
    const dynOffset = sig[sig.length - 1] & 0x0f;
    const bin =
      ((sig[dynOffset] & 0x7f) << 24) |
      ((sig[dynOffset + 1] & 0xff) << 16) |
      ((sig[dynOffset + 2] & 0xff) << 8) |
      (sig[dynOffset + 3] & 0xff);
    const otp = (bin % 1_000_000).toString().padStart(6, "0");
    if (constantTimeEqual(encoder.encode(otp), encoder.encode(code))) {
      return true;
    }
  }
  return false;
}

export async function verifyTurnstileToken(
  token: string | undefined,
  remoteIp: string,
  env: WorkerEnv
): Promise<boolean> {
  if (!env.TURNSTILE_SECRET_KEY) {
    return true;
  }
  if (!token || token.trim().length === 0) {
    return false;
  }
  const body = new URLSearchParams({
    secret: env.TURNSTILE_SECRET_KEY,
    response: token,
    remoteip: remoteIp,
  });
  try {
    const res = await fetch("https://challenges.cloudflare.com/turnstile/v0/siteverify", {
      method: "POST",
      body,
      signal: AbortSignal.timeout(5000),
    });
    if (!res.ok) return false;
    const data = (await res.json()) as { success?: boolean };
    return Boolean(data.success);
  } catch {
    return false;
  }
}
