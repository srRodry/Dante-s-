"""Run the compiled NEON scans against guarded input under Unicorn, without a device."""
import os
from pathlib import Path
import random
import subprocess
import tempfile

from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
from unicorn.arm64_const import (
    UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X2, UC_ARM64_REG_X3,
    UC_ARM64_REG_LR, UC_ARM64_REG_PC,
)

ROOT = Path(__file__).resolve().parents[2]
INCLUDE = ROOT / "thirdparty/rexglue-sdk/include"
NDK = Path(os.environ["ANDROID_NDK_HOME"])
CXX = NDK / "toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang++"

WRAPPER = b"""
#include <rex/graphics/pixel_gpu.h>
using namespace rex::graphics::pixel;
extern "C" int scan16(const uint16_t* src, uint32_t n, uint16_t reset) {
  if (Scan64(src, n, reset)) return 1;
  while (n--) if (*src++ == reset) return 1;
  return 0;
}
extern "C" int scan32(const uint32_t* src, uint32_t n, uint32_t reset, uint32_t mask) {
  if (Scan64(src, n, reset, mask)) return 1;
  while (n--) if ((*src++ & mask) == reset) return 1;
  return 0;
}
"""


def main():
    rng = random.Random(220)
    cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    with tempfile.TemporaryDirectory() as temp:
        obj = Path(temp) / "arm.o"
        subprocess.run([CXX, "-ffreestanding", "-fno-stack-protector", "-O3", "-std=c++23",
                        "-I", INCLUDE, "-x", "c++", "-c", "-", "-o", obj], input=WRAPPER, check=True)
        with obj.open("rb") as stream:
            elf = ELFFile(stream)
            cpu.mem_map(0x10000, 4096)
            cpu.mem_write(0x10000, elf.get_section_by_name(".text").data())
            functions = {s.name: 0x10000 + s["st_value"]
                         for s in elf.get_section_by_name(".symtab").iter_symbols()}
    cpu.mem_map(0x20000, 4096)
    cpu.reg_write(UC_ARM64_REG_LR, 0x10800)
    regs = [UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X2, UC_ARM64_REG_X3]
    cases = 0
    masks = [(2, 65535, 0xffff), (4, 0x00ffffff, 0x515354), (4, 0xffffff00, 0x78652300),
             (4, 0xff00ffff, 0x23003489), (4, 0xffff00ff, 0x14560045)]
    for width, mask, target in masks:
        for count in [*range(131), 255, 256, 257, 711, 1000]:
            original = bytearray(rng.randbytes(count * width))
            for pos in [-1, *range(min(count, 65)), count // 2, count - 1]:
                data = original.copy()
                if pos >= 0 and count:
                    value = target | (~mask & rng.getrandbits(width * 8))
                    data[width * pos:width * (pos + 1)] = value.to_bytes(width, "little")
                expected = any(int.from_bytes(data[k:k + width], "little") & mask == target
                               for k in range(0, len(data), width))
                # The next byte is unmapped. An overread raises a Unicorn fault.
                address = 0x21000 - len(data)
                if count:
                    cpu.mem_write(address, bytes(data))
                for reg, value in zip(regs, (address, count, target, mask)):
                    cpu.reg_write(reg, value)
                cpu.emu_start(functions["scan" + str(width * 8)], 0x10800, count=20000)
                if cpu.reg_read(UC_ARM64_REG_X0) != expected or cpu.reg_read(UC_ARM64_REG_PC) != 0x10800:
                    raise AssertionError((width, mask, count, pos))
                cases += 1
    print(f"ARM64 guarded scans passed: {cases}")


if __name__ == "__main__":
    main()
