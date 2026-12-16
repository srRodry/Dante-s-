// Build with C++20 and -Ithirdparty/rexglue-sdk/include after the three SDK patches.
#include <rex/graphics/pixel_gpu.h>
#include <cassert>
#include <cstdio>
#include <random>

using namespace rex::graphics::pixel;

#if defined(__aarch64__)
template <typename T>
void CheckScan(T* src, uint32_t n, T reset, T mask) {
  const T* p = src;
  uint32_t left = n;
  bool found;
  if constexpr (sizeof(T) == 2) found = Scan64(p, left, reset);
  else found = Scan64(p, left, reset, mask);
  if (!found) {
    assert(left == n % (64 / sizeof(T)) && p == src + n - left);
    while (left--) found |= (*p++ & mask) == reset;
  }
  bool expected = false;
  for (uint32_t i = 0; i < n; ++i) expected |= (src[i] & mask) == reset;
  assert(found == expected);
}
#endif

int main() {
  std::mt19937_64 rng(0x454108cf);
  uint32_t src[256];
  for (auto& v : src) v = uint32_t(rng());
  uint8_t packed[1026], expected[1026];
  auto check = [&](uint64_t bits) {
    std::memset(packed, 0xa5, sizeof(packed));
    std::memset(expected, 0xa5, sizeof(expected));
    size_t bytes = 1;
    for (int i = 0; i < 64; ++i) {
      if (bits & (uint64_t(1) << i)) {
        std::memcpy(expected + bytes, src + i * 4, 16);
        bytes += 16;
      }
    }
    assert(PackConstants(packed + 1, src, bits) == packed + bytes);
    assert(std::memcmp(packed, expected, sizeof(packed)) == 0);
  };
  check(0);
  for (unsigned i = 0; i < 64; ++i)
    for (unsigned j = i; j < 64; ++j) check((UINT64_MAX << i) & (UINT64_MAX >> (63 - j)));
  for (int i = 0; i < 100000; ++i) check(rng());
  for (int trial = 0; trial < 10000; ++trial) {
    const uint64_t resident[] = {rng(), rng()};
    for (unsigned i = 0; i < 3; ++i) {
      const uint32_t used = uint32_t(rng());
      uint32_t pending = 0;
      for (unsigned j = 0; j < 32; ++j) {
        unsigned index = i * 32 + j;
        if ((used & (1u << j)) && !(resident[index / 64] & (1ull << (index % 64)))) pending |= 1u << j;
      }
      assert(PendingFetches(used, i, resident) == pending);
    }
  }
  FrameWindow w;
  for (int i = 0; i < 95; ++i) w.Add(16667);
  for (int i = 0; i < 4; ++i) w.Add(50000);
  w.Add(2000001);
  assert(w.Percentile(95) == 17 && w.Percentile(99) == 50 && w.Percentile(100) == 1000);
  assert(w.worst_us == 2000001 && w.frames == 100 && w.slow == 1 && w.total_us == 3783366);
  std::puts("102081 constant masks, 30000 vertex fetch masks and swap metrics passed");
#if defined(__aarch64__)
  uint16_t s[280];
  uint32_t l[280];
  for (unsigned off = 0; off < 8; ++off) {
    for (unsigned n = 0; n <= 256; ++n) {
      for (unsigned pos = 0; pos <= n; ++pos) {
        std::fill_n(s, 280, 1);
        std::fill_n(l, 280, 1);
        s[off + pos] = 65535;
        l[off + pos] = 0xaf012345;
        CheckScan<uint16_t>(s + off, n, 65535, 65535);
        CheckScan<uint32_t>(l + off, n, 0x12345, 0xffffff);
        CheckScan<uint32_t>(l + off, n, 0xaf012300, 0xffffff00);
      }
    }
  }
  std::puts("NEON reset scans passed");
#endif
}
