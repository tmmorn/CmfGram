#![no_std]
use aes_gcm::{Aes256Gcm, KeyInit, Nonce, Tag, aead::AeadInPlace};
use sha2::{Digest, Sha256};
pub const MAX: usize = 89;
pub const HEADER: usize = 23;
pub const CODE_LEN: usize = 20;
pub const ALPHABET: &str = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
pub fn key(code: &[u8], dir: u8) -> [u8; 32] {
    let mut h = Sha256::new();
    h.update(b"WristGram-v1/");
    h.update([dir]);
    h.update(code);
    h.finalize().into()
}
pub fn valid_code(code: &[u8]) -> bool {
    code.len() == CODE_LEN && code.iter().all(|c| ALPHABET.as_bytes().contains(c))
}
pub fn hello(epoch: u64) -> [u8; 11] {
    let mut b = [0; 11];
    b[..3].copy_from_slice(b"T3H");
    b[3..].copy_from_slice(&epoch.to_le_bytes());
    b
}
// T3{W/P} + persisted watch epoch + random phone salt + sequence; authenticated as AAD.
// Keys differ by direction; salt||sequence is the 96-bit GCM nonce. Every frame is <=128 bytes.
pub fn seal(
    k: &[u8; 32],
    direction: u8,
    epoch: u64,
    salt: [u8; 8],
    seq: u32,
    plain: &[u8],
    out: &mut [u8; 128],
) -> Option<usize> {
    if plain.is_empty() || plain.len() > MAX || seq == 0 {
        return None;
    }
    out[..2].copy_from_slice(b"T3");
    out[2] = direction;
    out[3..11].copy_from_slice(&epoch.to_le_bytes());
    out[11..19].copy_from_slice(&salt);
    out[19..23].copy_from_slice(&seq.to_le_bytes());
    let (header, rest) = out.split_at_mut(HEADER);
    rest[..plain.len()].copy_from_slice(plain);
    let tag = Aes256Gcm::new_from_slice(k)
        .ok()?
        .encrypt_in_place_detached(
            Nonce::from_slice(&header[11..23]),
            header,
            &mut rest[..plain.len()],
        )
        .ok()?;
    rest[plain.len()..plain.len() + 16].copy_from_slice(&tag);
    Some(HEADER + plain.len() + 16)
}
pub fn open(
    k: &[u8; 32],
    direction: u8,
    epoch: u64,
    salt: Option<[u8; 8]>,
    prev: u32,
    packet: &[u8],
    out: &mut [u8; MAX],
) -> Option<(usize, [u8; 8], u32)> {
    if packet.len() < 40
        || packet.len() > 128
        || &packet[..2] != b"T3"
        || packet[2] != direction
        || packet[3..11] != epoch.to_le_bytes()
    {
        return None;
    }
    let s: [u8; 8] = packet[11..19].try_into().ok()?;
    if salt.is_some_and(|x| x != s) {
        return None;
    }
    let seq = u32::from_le_bytes(packet[19..23].try_into().ok()?);
    if seq <= prev {
        return None;
    }
    let n = packet.len() - HEADER - 16;
    out[..n].copy_from_slice(&packet[HEADER..HEADER + n]);
    Aes256Gcm::new_from_slice(k)
        .ok()?
        .decrypt_in_place_detached(
            Nonce::from_slice(&packet[11..23]),
            &packet[..HEADER],
            &mut out[..n],
            Tag::from_slice(&packet[HEADER + n..]),
        )
        .ok()?;
    Some((n, s, seq))
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn roundtrip() {
        let c = b"ABCDEFGHJKLMNPQRSTUV";
        assert!(valid_code(c));
        let k = key(c, b'W');
        let mut p = [0; 128];
        let n = seal(&k, b'W', 42, [9; 8], 1, b"hello", &mut p).unwrap();
        let mut b = [0; MAX];
        assert_eq!(
            open(&k, b'W', 42, Some([9; 8]), 0, &p[..n], &mut b)
                .unwrap()
                .0,
            5
        );
        assert_eq!(&b[..5], b"hello");
        assert!(open(&k, b'W', 42, Some([9; 8]), 1, &p[..n], &mut b).is_none());
        p[25] ^= 1;
        assert!(open(&k, b'W', 42, Some([9; 8]), 0, &p[..n], &mut b).is_none());
    }
    #[test]
    fn vector() {
        let mut p = [0; 128];
        let n = seal(
            &key(b"ABCDEFGHJKLMNPQRSTUV", b'W'),
            b'W',
            42,
            [9; 8],
            1,
            b"hello",
            &mut p,
        )
        .unwrap();
        let expected = include_str!("../../tests/vector.hex").trim();
        let mut i = 0;
        for v in expected.as_bytes().chunks_exact(2) {
            let d = |x: u8| if x >= b'a' { x - b'a' + 10 } else { x - b'0' };
            assert_eq!(p[i], d(v[0]) * 16 + d(v[1]));
            i += 1;
        }
        assert_eq!(i, n);
    }
}
