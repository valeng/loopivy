'use strict';

/**
 * AES-GCM with a key of 128 bits. Every browser has it, but keeps it from pages without https, and a TV at home cannot have
 * that. Only the half that encrypts: the TV reads it with Android's own, and a test compares the two.
 */
const BLOCK = 16;
const ROUNDS = 10;
const START_BYTES = 12;

/** Twice a byte, in the arithmetic of AES. */
const twice = (byte) => (byte << 1) ^ (byte & 0x80 ? 0x11b : 0);

/** What AES swaps each byte for. It goes through all bytes with their inverse: one times 3 while the other goes by 3. */
const SWAPS = (() => {
  const swaps = new Uint8Array(256);
  let byte = 1;
  let inverse = 1;
  do {
    byte ^= twice(byte);
    inverse ^= inverse << 1;
    inverse ^= inverse << 2;
    inverse ^= inverse << 4;
    inverse &= 0xff;
    if (inverse & 0x80) inverse ^= 0x09;
    const doubled = inverse * 0x101; // So that a shift turns it around.
    swaps[byte] = 0x63 ^ inverse ^ (doubled >> 7) ^ (doubled >> 6) ^ (doubled >> 5) ^ (doubled >> 4);
  } while (byte !== 1);
  swaps[0] = 0x63;
  return swaps;
})();

function roundKeysOf(key) {
  const keys = new Uint8Array(BLOCK * (ROUNDS + 1));
  keys.set(key);
  let round = 1;
  for (let i = BLOCK; i < keys.length; i += 4) {
    let word = [...keys.subarray(i - 4, i)];
    if (i % BLOCK === 0) {
      word = [word[1], word[2], word[3], word[0]].map((byte) => SWAPS[byte]);
      word[0] ^= round;
      round = twice(round);
    }
    word.forEach((byte, j) => { keys[i + j] = keys[i + j - BLOCK] ^ byte; });
  }
  return keys;
}

function encryptBlock(keys, block) {
  let state = block.map((byte, i) => byte ^ keys[i]);
  for (let round = 1; round <= ROUNDS; round += 1) {
    const moved = state.map((_, i) => SWAPS[state[(i * 5) % BLOCK]]);
    state = moved.map((byte, i) => {
      const next = (step) => moved[(i & ~3) + ((i + step) & 3)];
      const mixed = round === ROUNDS ? byte : twice(byte ^ next(1)) ^ next(1) ^ next(2) ^ next(3);
      return mixed ^ keys[round * BLOCK + i];
    });
  }
  return state;
}

const numberOf = (bytes) => bytes.reduce((number, byte) => (number << 8n) | BigInt(byte), 0n);

/** In the arithmetic of GCM, where the first bit is the lowest. */
function times(one, other) {
  let product = 0n;
  let part = other;
  for (let bit = 127n; bit >= 0n; bit -= 1n) {
    if ((one >> bit) & 1n) product ^= part;
    part = part & 1n ? (part >> 1n) ^ (0xe1n << 120n) : part >> 1n;
  }
  return product;
}

/** [start] is never used twice with the same key. Returns [bytes] encrypted, and then the seal that shows any change. */
function encrypt(bytes, key, start) {
  const keys = roundKeysOf(key);
  const mask = (count) => {
    const block = new Uint8Array(BLOCK);
    block.set(start);
    new DataView(block.buffer).setUint32(START_BYTES, count);
    return encryptBlock(keys, block);
  };
  const hidden = new Uint8Array(bytes.length + BLOCK);
  const factor = numberOf(encryptBlock(keys, new Uint8Array(BLOCK)));
  let seal = 0n;
  for (let i = 0; i < bytes.length; i += BLOCK) {
    const covered = mask(2 + i / BLOCK);
    const block = new Uint8Array(BLOCK); // The last one ends with zeros.
    block.set(bytes.slice(i, i + BLOCK).map((byte, j) => byte ^ covered[j]));
    hidden.set(block, i);
    seal = times(seal ^ numberOf(block), factor);
  }
  seal = times(seal ^ BigInt(bytes.length * 8), factor) ^ numberOf(mask(1));
  for (let i = BLOCK - 1; i >= 0; i -= 1, seal >>= 8n) hidden[bytes.length + i] = Number(seal & 0xffn);
  return hidden;
}

/** For the TV only: its `openSealed` reads it with the same [key], which comes from the QR code. */
function seal(text, key) {
  const keyBytes = Uint8Array.from(atob(key.replaceAll('-', '+').replaceAll('_', '/')), (letter) => letter.charCodeAt(0));
  const start = crypto.getRandomValues(new Uint8Array(START_BYTES));
  const hidden = encrypt(new TextEncoder().encode(text), keyBytes, start);
  return btoa(String.fromCharCode(...start, ...hidden));
}
