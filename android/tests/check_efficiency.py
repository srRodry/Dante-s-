"""Compare the SDK sparse scan with a scalar oracle and test both SDL mixer snapshots."""
from pathlib import Path
import subprocess
import tempfile

SDK = Path(__file__).resolve().parents[2] / "thirdparty/rexglue-sdk"
src = (SDK / "src/system/xmemory.cpp").read_text()
begin = src.index("      const uint64_t watched =", src.index("// A callback may extend"))
end = src.index("      if (unprotect_page)", begin)
program = r"""
#include <rex/audio/downmix.h>
#include <algorithm>
#include <array>
#include <cassert>
#include <cstdint>
#include <random>
#include <vector>

struct Flags { uint64_t notify_on_invalidation; };
int main() {
  using namespace rex::audio;
  StereoFold fold{};
  SurroundMix mix{};
  fold.center = .25f;
  mix.center = .75f;
  SetStereoFold(fold);
  SetSurroundMix(mix);
  SetOutputGain(.5f);
  fold.center = mix.center = 0;
  assert(SnapshotOutputMix(&fold, nullptr) == .5f && fold.center == .25f && mix.center == 0);
  assert(SnapshotOutputMix(nullptr, &mix) == .5f && mix.center == .75f);
  std::mt19937_64 rng(715);
  for (int trial=0; trial<100000; ++trial) {
    std::array<Flags,17> system_page_flags_{};
    for (auto &block : system_page_flags_) {
      if (trial%4 == 0) block.notify_on_invalidation = UINT64_MAX;
      if (trial%4 == 1) block.notify_on_invalidation = rng();
      if (trial%4 == 2 && rng()%3 == 0) block.notify_on_invalidation = 1ull << (rng()%64);
    }
    uint32_t first = rng()%128;
    uint32_t system_page_last = first + rng()%(1088-first);
    uint32_t unprotect_system_page_first = UINT32_MAX;
    std::vector<unsigned> want, got;
    for (uint32_t i=first; i<=system_page_last; ++i)
      if ((system_page_flags_[i>>6].notify_on_invalidation >> (i&63)) & 1u)
        if (i%5) want.push_back(i);
    for (uint32_t i=first; i<=system_page_last; ++i) {
""" + src[begin:end] + r"""
      if (unprotect_page && i%5) {
        if (unprotect_system_page_first == UINT32_MAX) unprotect_system_page_first = i;
      } else if (unprotect_system_page_first != UINT32_MAX) {
        for (auto k=unprotect_system_page_first;k<i;++k) got.push_back(k);
        unprotect_system_page_first=UINT32_MAX;
      }
    }
    if (unprotect_system_page_first != UINT32_MAX)
      for (auto k=unprotect_system_page_first;k<=system_page_last;++k) got.push_back(k);
    assert(got==want);
  }
}
"""
with tempfile.TemporaryDirectory() as temp:
    exe = Path(temp) / "check"
    subprocess.run(["g++", "-std=c++20", "-O2", "-fsanitize=undefined", "-fno-sanitize-recover=all",
                    "-I", str(SDK / "include"), str(SDK / "src/audio/downmix.cpp"),
                    "-x", "c++", "-", "-o", str(exe)], input=program, text=True, check=True)
    subprocess.run([str(exe)], check=True)
print("100000 page ranges and both mixer snapshots passed")
