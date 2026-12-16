"""Run the 0.8.8-beta ARM64 render-size hook from a built APK against synthetic memory.

Requires Unicorn. The pinned digest covers the symbol offsets, GOT layout and guest
addresses below. This tests the size registers and surface globals, not Vulkan or gameplay.
"""
from hashlib import sha256
from struct import pack, unpack
from sys import argv
from zipfile import ZipFile

from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
from unicorn.arm64_const import (
    UC_ARM64_REG_LR, UC_ARM64_REG_PC, UC_ARM64_REG_SP, UC_ARM64_REG_TPIDR_EL0,
    UC_ARM64_REG_X0, UC_ARM64_REG_X1,
)

MAIN_HASH = "7658e8246b55e4ada856bd2d6763d6fd7339ca2121c2c844e846e278918b04e7"
ENTRY = 0xB682B8  # RenderSizeHook(Register& r29, Register& r30)
RETURN = 0x10100
REGISTERS = 0x10200
GUEST = 0x100000000
PAGE = GUEST + 0x82C98000
DIMENSIONS = (0x740, 0x744, 0x75C, 0x760)
NATIVE = (1280, 720)


def prepare(apk):
    with ZipFile(apk) as package:
        main = package.read("lib/arm64-v8a/libmain.so")
    if sha256(main).hexdigest() != MAIN_HASH:
        raise SystemExit("Expected the upstream 0.8.8-beta ARM64 libmain.so")
    cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    for addr in (0x10000, ENTRY & ~4095, 0x23FA000, 0x244F000, 0x2505000, PAGE):
        cpu.mem_map(addr, 4096)
    cpu.mem_write(ENTRY, main[ENTRY:ENTRY + 512])
    # Resolve only the five GLOB_DAT entries the hook uses. No Android loader needed.
    for got, target in ((0x640, 0x52C0), (0x648, 0x52B8), (0x650, 0x52C8),
                        (0x658, 0x52CC), (0x660, 0x52D0)):
        cpu.mem_write(0x244F000 + got, pack("<Q", 0x2500000 + target))
    cpu.mem_write(0x25052C0, b"\x01")  # logging category already initialized
    cpu.mem_write(0x23FA6F0, pack("<II", 0xD2800000, 0xD65F03C0))  # GetLoggerRaw returns null
    cpu.reg_write(UC_ARM64_REG_TPIDR_EL0, 0x10300)
    return cpu


def check(cpu, request, expected, initial=NATIVE, mapped=True):
    cpu.mem_write(0x25052C8, pack("<IIQ", *request, GUEST if mapped else 0))
    cpu.mem_write(REGISTERS, pack("<QQ", initial[1], initial[0]))
    before = bytearray([0xAA]) * 4096
    for offset, dimension in zip(DIMENSIONS, initial * 2):
        before[offset:offset + 2] = pack(">H", dimension)
    cpu.mem_write(PAGE, bytes(before))
    cpu.reg_write(UC_ARM64_REG_SP, 0x11000)
    cpu.reg_write(UC_ARM64_REG_LR, RETURN)
    cpu.reg_write(UC_ARM64_REG_X0, REGISTERS)
    cpu.reg_write(UC_ARM64_REG_X1, REGISTERS + 8)
    cpu.emu_start(ENTRY, RETURN, count=200)
    after = before.copy()
    for offset, dimension in zip(DIMENSIONS, expected * 2):
        after[offset:offset + 2] = pack(">H", dimension)
    registers = unpack("<QQ", cpu.mem_read(REGISTERS, 16))[::-1]
    if (cpu.reg_read(UC_ARM64_REG_PC) != RETURN or registers != expected
            or cpu.mem_read(PAGE, 4096) != after):
        raise AssertionError((initial, request, registers, expected))
    print(f"PASS {initial} request={request} mapped={mapped} -> {registers}")


if __name__ == "__main__":
    machine = prepare(argv[1])
    for size in ((640, 360), (800, 450), (960, 540), (1120, 630), NATIVE):
        check(machine, size, size)
    check(machine, (0, 0), NATIVE)  # omitted --render_resolution
    check(machine, (1920, 1080), NATIVE)
    check(machine, (1120, 630), (720, 480), initial=(720, 480))
    check(machine, (1120, 630), NATIVE, mapped=False)
