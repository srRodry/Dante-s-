// Synthetic CPU microbenchmark. No frame rate or power inference.
#include <rex/graphics/pixel_gpu.h>
#include <algorithm>
#include <chrono>
#include <iostream>
#include <random>
#include <vector>

namespace {
uint32_t registers[256];
alignas(64) uint8_t dst[1024];

[[gnu::noinline]] size_t Reference(uint64_t bits) {
  uint8_t* end = dst;
  while (bits) {
    unsigned shift = std::countr_zero(bits);
    bits &= ~(1ull << shift);
    std::memcpy(end, &registers[shift * 4], 16);
    end += 16;
  }
  return end - dst;
}

[[gnu::noinline]] size_t Packed(uint64_t bits) {
  return rex::graphics::pixel::PackConstants(dst, registers, bits) - dst;
}
}  // namespace

int main() {
  std::mt19937_64 rng(454108);
  for (auto& n : registers) n = uint32_t(rng());
  for (auto layout : {"full", "grouped", "sparse", "random"}) {
    uint64_t sets[2048];
    for (auto& mask : sets) {
      switch (layout[0]) {
        case 'f': mask = UINT64_MAX; break;
        case 'g': mask = 0x0000FFFFF00F0FFFULL << (rng() % 10); break;
        case 's': mask = rng() & rng() & rng() & rng(); break;
        default: mask = rng(); break;
      }
    }
    std::vector<double> samples[2];
    for (int rep = 0; rep < 12; ++rep) {
      for (int pass = 0; pass < 2; ++pass) {
        int id = pass ^ (rep % 2);
        auto fn = id ? Packed : Reference;
        auto start = std::chrono::steady_clock::now();
        for (int j = 0; j < 160; ++j) {
          for (auto mask : sets) {
            auto n = fn(mask);
            asm volatile("" : : "r"(n) : "memory");
          }
        }
        auto elapsed = std::chrono::steady_clock::now() - start;
        double ns = std::chrono::duration<double, std::nano>(elapsed).count();
        if (rep >= 3) samples[id].push_back(ns / (2048 * 160));
      }
    }
    for (auto& v : samples) std::sort(v.begin(), v.end());
    std::cout << layout << " reference_ns=" << samples[0][4] << " packed_ns=" << samples[1][4] << '\n';
  }
}
