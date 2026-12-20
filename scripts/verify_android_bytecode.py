#!/usr/bin/env python3
"""Fast static bytecode gate for the Lindo Compose / Android build (~2-3 s, stdlib only).

Two independent checks, both aimed at bugs that unit tests cannot see:

1. JVM `Code` attribute limits (compiled `do_/linux/lindo/**/*.class` under composeApp/build/)
   Any method whose `code_length` >= 62,500 bytes fails (hard JVM limit is 65,535, and a few
   more lines of Compose code silently push a method over the cliff).

2. Android DEX D8 `registers >= 256` truncation (needs an APK; see --apk / --require-apk)
   AGP 8.13.2's D8 can emit corrupt 8-bit register operands in methods with >= 256 registers
   (typically giant @Composable functions). The result compiles and passes every JVM test but
   is rejected by ART at class-verification time on a real device:
       VerifyError: [0x27C] register v1 has type Reference: kotlin.jvm.functions.Function1
                    but expected Integer          (ComposerSheetKt.ComposerSheet, Android 16)
   This script disassembles every `Ldo_/linux/lindo/` method with `registers >= 256` (`dexdump -d`)
   and runs a forward dataflow over its control-flow graph (branches, switch payloads read from
   the dex, try/catch handlers), tracking a Scalar / Reference / Wide / Uninitialised category per
   register -- the same category check ART's class verifier performs. Any use that finds the wrong
   category on some path (an int op on a Reference, a Reference expected but an int found, an
   uninitialised register, invoke arguments that do not match the callee descriptor) is reported
   with the ART-style address, e.g. `[0x027c] and-int/lit8 v34, v1, #int 6: register v1 has type
   Reference but expected Integer`.
   Validation: flags the broken 1510 APK at exactly ART's address and reports zero violations
   across ~27k methods of each ART-verified APK (builds 164/165/166).

Usage:
  scripts/verify_android_bytecode.py                       # JVM scan (+ DEX scan if the release APK exists)
  scripts/verify_android_bytecode.py --apk path/to.apk     # force a specific APK
  scripts/verify_android_bytecode.py --require-apk         # fail if no APK to scan
  scripts/verify_android_bytecode.py --skip-jvm | --skip-dex
  scripts/verify_android_bytecode.py --self-test           # prove the analyzer still catches the bug

Exit codes: 0 clean, 1 violations found, 2 tool/usage error (missing APK/dexdump when required).
"""
from __future__ import annotations

import argparse
import concurrent.futures
import glob
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import time
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
JVM_CODE_LIMIT = 65535
JVM_FAIL_THRESHOLD = 62500
LINDO_CLASS_PREFIX = "do_/linux/lindo/"
LINDO_DEX_PREFIX = "Ldo_/linux/lindo/"
DEFAULT_APK = os.path.join(ROOT, "composeApp/build/outputs/apk/release/composeApp-release.apk")
CLASS_DIRS = (
    ("release", "composeApp/build/tmp/kotlin-classes/release"),
    ("debug", "composeApp/build/tmp/kotlin-classes/debug"),
    ("desktop-main", "composeApp/build/classes/kotlin/desktop/main"),
)
SELF_TEST_BAD = "/Users/lushuo/.gemini/antigravity/brain/6f529b3a-83ec-45a2-9618-f296cde85f5d/scratch/dl-release-1510/Lindo-1.1.60-preview-20261211-1510-android-arm64.apk"
SELF_TEST_GOOD = "/Users/lushuo/.gemini/antigravity/brain/6f529b3a-83ec-45a2-9618-f296cde85f5d/scratch/dl-release-1800/Lindo-1.1.60-preview-20261211-1800-android-arm64.apk"


# --------------------------------------------------------------------------------------------
# 1. JVM class-file scan
# --------------------------------------------------------------------------------------------
def _skip_attributes(data, pos):
    count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    for _ in range(count):
        pos += 6 + struct.unpack_from(">I", data, pos + 2)[0]
    return pos


def parse_class_methods(path):
    """Return [(method_name, code_length, max_locals, max_stack)] for one .class file."""
    with open(path, "rb") as fh:
        data = fh.read()
    if data[:4] != b"\xca\xfe\xba\xbe":
        return []
    pos = 8
    cp_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    utf8 = {}
    i = 1
    while i < cp_count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            ln = struct.unpack_from(">H", data, pos)[0]
            pos += 2
            utf8[i] = data[pos:pos + ln]
            pos += ln
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            pos += 4
        elif tag in (5, 6):
            pos += 8
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            pos += 2
        elif tag == 15:
            pos += 3
        else:
            raise ValueError("unknown constant pool tag %d in %s" % (tag, path))
        i += 1
    pos += 6  # access_flags, this_class, super_class
    pos += 2 + 2 * struct.unpack_from(">H", data, pos)[0]  # interfaces
    field_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    for _ in range(field_count):
        pos += 6  # access, name, descriptor
        pos = _skip_attributes(data, pos)
    method_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    out = []
    for _ in range(method_count):
        name_idx = struct.unpack_from(">H", data, pos + 2)[0]
        pos += 6
        attr_count = struct.unpack_from(">H", data, pos)[0]
        pos += 2
        for _ in range(attr_count):
            aname_idx, alen = struct.unpack_from(">HI", data, pos)
            if utf8.get(aname_idx) == b"Code":
                max_stack, max_locals, code_len = struct.unpack_from(">HHI", data, pos + 6)
                out.append((utf8.get(name_idx, b"?").decode("utf-8", "replace"), code_len, max_locals, max_stack))
            pos += 6 + alen
    return out


def jvm_scan():
    dirs = []
    for label, rel in CLASS_DIRS:
        base = os.path.join(ROOT, rel, LINDO_CLASS_PREFIX)
        if os.path.isdir(base):
            dirs.append((label, base))
    if not dirs:
        print("[jvm] SKIP: no compiled classes under composeApp/build/ (run a Gradle compile first)")
        return True
    classes = methods = 0
    worst_len = (0, "", "")
    worst_locals = (0, "", "")
    failures = []
    for label, base in dirs:
        for dirpath, _, files in os.walk(base):
            for fn in files:
                if not fn.endswith(".class"):
                    continue
                path = os.path.join(dirpath, fn)
                classes += 1
                cname = LINDO_CLASS_PREFIX + os.path.relpath(path, base).replace(os.sep, "/")[:-6]
                for name, code_len, max_locals, _ in parse_class_methods(path):
                    methods += 1
                    if code_len > worst_len[0]:
                        worst_len = (code_len, "%s.%s" % (cname, name), label)
                    if max_locals > worst_locals[0]:
                        worst_locals = (max_locals, "%s.%s" % (cname, name), label)
                    if code_len >= JVM_FAIL_THRESHOLD:
                        failures.append((code_len, "%s.%s" % (cname, name), label))
    print("[jvm] scanned %d classes / %d methods in %s" % (classes, methods, ", ".join(l for l, _ in dirs)))
    print("[jvm] max code_length: %d B (%.1f%% of 64KB)  %s [%s]" % (
        worst_len[0], worst_len[0] * 100.0 / JVM_CODE_LIMIT, worst_len[1], worst_len[2]))
    print("[jvm] max max_locals : %d  %s [%s]" % worst_locals)
    if failures:
        for code_len, name, label in sorted(failures, reverse=True):
            print("[jvm] FAIL: %s code_length=%d >= %d (JVM hard limit %d) [%s]" % (
                name, code_len, JVM_FAIL_THRESHOLD, JVM_CODE_LIMIT, label))
        print("[jvm] Fix: extract part of the composable into separate @Composable functions.")
        return False
    return True


# --------------------------------------------------------------------------------------------
# 2. DEX D8 >=256-register truncation scan
# --------------------------------------------------------------------------------------------
SCALAR, REF, WIDE = "scalar", "ref", "wide"

# Per-register type bit set (merge = bitwise OR, so one Python int holds the whole register file).
B_SCALAR, B_REF, B_WIDE_LO, B_WIDE_HI, B_ZERO, B_UNINIT, B_ANY = 1, 2, 4, 8, 16, 32, 64
B_WIDE_ANY = B_WIDE_LO | B_WIDE_HI
CAT_BITS = {SCALAR: B_SCALAR, REF: B_REF, WIDE: B_WIDE_LO}

# (mnemonics whose first operand is NOT a destination register)
NO_WRITE_PREFIXES = (
    "invoke", "return", "if-", "goto", "throw", "monitor", "check-cast", "iput", "sput", "aput",
    "packed-switch", "sparse-switch", "fill-array-data", "filled-new-array", "nop",
)
ARITH_RE = re.compile(r"^(add|sub|mul|div|rem|and|or|xor|shl|shr|ushr)-(int|long|float|double)$")
UNARY_RE = re.compile(r"^(neg|not)-(int|long|float|double)$")
CONV_RE = re.compile(r"^(int|long|float|double)-to-(int|long|float|double|byte|char|short)$")
CMP_BASES = ("cmpl-float", "cmpg-float", "cmpl-double", "cmpg-double", "cmp-long")
IF_SCALAR_BASES = ("if-lt", "if-ge", "if-gt", "if-le", "if-ltz", "if-gez", "if-gtz", "if-lez")
CAN_THROW_PREFIXES = (
    "invoke", "filled-new-array", "new-instance", "new-array", "const-string", "const-class", "const-method",
    "check-cast", "instance-of", "array-length", "aget", "aput", "iget", "iput", "sget", "sput",
    "monitor-", "throw", "fill-array-data",
)
HEX_RE = re.compile(r"^[0-9a-f]+$")


def can_throw(mn):
    """Mirror ART's `kThrow` opcode flag: only these instructions feed state into catch handlers."""
    base = mn.split("/")[0]
    if base.startswith(CAN_THROW_PREFIXES):
        return True
    return base.startswith(("div-int", "rem-int", "div-long", "rem-long"))
REG_RE = re.compile(r"^v\d+$")
INVOKE_DESC_RE = re.compile(r":\(([^)]*)\)")


def descriptor_arg_categories(inner):
    """Per-argument categories (one entry per argument; WIDE args occupy two registers)."""
    cats = []
    i = 0
    while i < len(inner):
        c = inner[i]
        if c in "ZBSCIF":
            cats.append(SCALAR)
            i += 1
        elif c in "JD":
            cats.append(WIDE)
            i += 1
        elif c == "L":
            cats.append(REF)
            i = inner.index(";", i) + 1
        elif c == "[":
            j = i
            while inner[j] == "[":
                j += 1
            if inner[j] == "L":
                j = inner.index(";", j)
            cats.append(REF)
            i = j + 1
        else:
            raise ValueError("bad descriptor fragment %r" % inner)
    return cats


def parse_operand_registers(rest):
    regs = []
    for tok in rest.split(", "):
        tok = tok.strip()
        if REG_RE.match(tok):
            regs.append(int(tok[1:]))
        else:
            break
    return regs


def decode(mn, rest, offset):
    """Decode one instruction into
    (writes, scalar_reads, ref_reads, wide_reads, cond_zero_reads, eq_pairs, flow).

    writes          : [(reg, bitmask)]
    scalar_reads    : registers that must hold a scalar/zero (not Reference / Wide / uninitialised)
    ref_reads       : registers that must hold a Reference/zero (not scalar / Wide / uninitialised)
    wide_reads      : [(rLo, rHi)] register pairs that must hold (WideLo, WideHi)
    cond_zero_reads : registers tested by if-eqz/if-nez (not Wide / uninit / Scalar|Ref conflict)
    eq_pairs        : [(r0, r1)] pairs compared by if-eq/if-ne (both scalar-compatible or both ref-compatible)
    flow            : None | ("goto", target) | ("if", target) | ("switch", payload) | ("end", None)
    """
    base = mn.split("/")[0]
    writes, sreads, rreads, wreads, zreads, eqpairs, flow = [], [], [], [], [], [], None

    if base.startswith("invoke") or base.startswith("filled-new-array"):
        if "{" in rest and "}" in rest:
            inside = rest[rest.index("{") + 1:rest.index("}")]
            if ".." in inside:
                lo, hi = [int(x) for x in re.findall(r"v(\d+)", inside)[:2]]
                regs = list(range(lo, hi + 1))
            elif inside.strip():
                regs = [int(x) for x in re.findall(r"v(\d+)", inside)]
            else:
                regs = []
            if base.startswith("invoke"):
                m = INVOKE_DESC_RE.search(rest)
                if m is not None:
                    try:
                        cats = descriptor_arg_categories(m.group(1))
                    except ValueError:
                        cats = None
                    if cats is not None:
                        if not base.startswith(("invoke-static", "invoke-custom")):
                            cats = [REF] + cats
                        idx = 0
                        for cat in cats:
                            if idx >= len(regs):
                                break
                            if cat == SCALAR:
                                sreads.append(regs[idx])
                            elif cat == REF:
                                rreads.append(regs[idx])
                            elif cat == WIDE and idx + 1 < len(regs):
                                wreads.append((regs[idx], regs[idx + 1]))
                            idx += 2 if cat == WIDE else 1
            else:
                mt = re.search(r"(\[[^\s,]+)", rest)
                is_obj_arr = mt is not None and (mt.group(1).startswith("[L") or mt.group(1).startswith("[["))
                if is_obj_arr:
                    rreads.extend(regs)
                else:
                    sreads.extend(regs)
        return writes, sreads, rreads, wreads, zreads, eqpairs, flow

    regs = parse_operand_registers(rest)
    last_tok = rest.split(", ")[-1].strip() if rest else ""

    def target():
        return int(last_tok, 16) if HEX_RE.match(last_tok) else None

    if base in ("move", "move-object", "move-wide"):
        if len(regs) >= 2:
            if base == "move":
                sreads.append(regs[1])
                writes.append((regs[0], B_SCALAR))
            elif base == "move-object":
                rreads.append(regs[1])
                writes.append((regs[0], B_REF))
            else:
                wreads.append((regs[1], regs[1] + 1))
                writes.append((regs[0], B_WIDE_LO))
                writes.append((regs[0] + 1, B_WIDE_HI))
    elif base in ("move-result", "move-result-object", "move-result-wide", "move-exception"):
        if regs:
            if base == "move-result-wide":
                writes.append((regs[0], B_WIDE_LO))
                writes.append((regs[0] + 1, B_WIDE_HI))
            else:
                writes.append((regs[0], B_SCALAR if base == "move-result" else B_REF))
    elif base == "const":
        if regs:
            zero = re.search(r"#int 0(?:\s|$)", rest) is not None
            writes.append((regs[0], B_ZERO if zero else B_SCALAR))
    elif base == "const-wide":
        if regs:
            writes.append((regs[0], B_WIDE_LO))
            writes.append((regs[0] + 1, B_WIDE_HI))
    elif base in ("const-string", "const-class", "const-method-handle", "const-method-type", "new-instance"):
        if regs:
            writes.append((regs[0], B_REF))
    elif base == "new-array":
        if regs:
            if len(regs) >= 2:
                sreads.append(regs[1])
            writes.append((regs[0], B_REF))
    elif base == "instance-of":
        if regs:
            if len(regs) >= 2:
                rreads.append(regs[1])
            writes.append((regs[0], B_SCALAR))
    elif base == "array-length":
        if regs:
            if len(regs) >= 2:
                rreads.append(regs[1])
            writes.append((regs[0], B_SCALAR))
    elif base.startswith("iget") or base.startswith("sget") or base.startswith("aget"):
        if regs:
            wide = base.endswith("-wide")
            mask = B_REF if base.endswith("-object") else B_WIDE_LO if wide else B_SCALAR
            if base.startswith("iget") and len(regs) >= 2:
                rreads.append(regs[1])
            if base.startswith("aget") and len(regs) >= 3:
                rreads.append(regs[1])
                sreads.append(regs[2])
            writes.append((regs[0], mask))
            if wide:
                writes.append((regs[0] + 1, B_WIDE_HI))
    elif base.startswith("iput") and len(regs) >= 2:
        rreads.append(regs[1])
        if base.endswith("-object"):
            rreads.append(regs[0])
        elif base.endswith("-wide"):
            wreads.append((regs[0], regs[0] + 1))
        else:
            sreads.append(regs[0])
    elif base.startswith("sput"):
        if regs:
            if base.endswith("-object"):
                rreads.append(regs[0])
            elif base.endswith("-wide"):
                wreads.append((regs[0], regs[0] + 1))
            else:
                sreads.append(regs[0])
    elif base.startswith("aput") and len(regs) >= 3:
        rreads.append(regs[1])
        sreads.append(regs[2])
        if base.endswith("-object"):
            rreads.append(regs[0])
        elif base.endswith("-wide"):
            wreads.append((regs[0], regs[0] + 1))
        else:
            sreads.append(regs[0])
    elif base in CMP_BASES:
        if regs:
            if len(regs) >= 3:
                if base in ("cmpl-double", "cmpg-double", "cmp-long"):
                    wreads.append((regs[1], regs[1] + 1))
                    wreads.append((regs[2], regs[2] + 1))
                else:
                    sreads.append(regs[1])
                    sreads.append(regs[2])
            writes.append((regs[0], B_SCALAR))
    elif base == "return-object":
        if regs:
            rreads.append(regs[0])
        flow = ("end", None)
    elif base == "return":
        if regs:
            sreads.append(regs[0])
        flow = ("end", None)
    elif base == "return-wide":
        if regs:
            wreads.append((regs[0], regs[0] + 1))
        flow = ("end", None)
    elif base in ("return-void", "throw"):
        if base == "throw" and regs:
            rreads.append(regs[0])
        flow = ("end", None)
    elif base in ("monitor-enter", "monitor-exit", "check-cast"):
        if regs:
            rreads.append(regs[0])
    elif base == "goto":
        flow = ("goto", target())
    elif base.startswith("if-"):
        if base in IF_SCALAR_BASES:
            sreads.extend(regs[:2])
        elif base in ("if-eqz", "if-nez") and regs:
            zreads.append(regs[0])
        elif base in ("if-eq", "if-ne") and len(regs) >= 2:
            eqpairs.append((regs[0], regs[1]))
        flow = ("if", target())
    elif base in ("packed-switch", "sparse-switch"):
        if regs:
            sreads.append(regs[0])
        flow = ("switch", target())
    elif base == "fill-array-data":
        if regs:
            rreads.append(regs[0])
    elif base.startswith(NO_WRITE_PREFIXES):
        pass
    else:
        m = CONV_RE.match(base)
        if m:
            if regs:
                if len(regs) >= 2:
                    if m.group(1) in ("long", "double"):
                        wreads.append((regs[1], regs[1] + 1))
                    else:
                        sreads.append(regs[1])
                wide = m.group(2) in ("long", "double")
                writes.append((regs[0], B_WIDE_LO if wide else B_SCALAR))
                if wide:
                    writes.append((regs[0] + 1, B_WIDE_HI))
            return writes, sreads, rreads, wreads, zreads, eqpairs, flow
        m = UNARY_RE.match(base)
        if m:
            if regs:
                if len(regs) >= 2:
                    if m.group(2) in ("long", "double"):
                        wreads.append((regs[1], regs[1] + 1))
                    else:
                        sreads.append(regs[1])
                wide = m.group(2) in ("long", "double")
                writes.append((regs[0], B_WIDE_LO if wide else B_SCALAR))
                if wide:
                    writes.append((regs[0] + 1, B_WIDE_HI))
            return writes, sreads, rreads, wreads, zreads, eqpairs, flow
        m = ARITH_RE.match(base)
        is_rsub = base == "rsub-int"
        if m or is_rsub:
            op = "rsub" if is_rsub else m.group(1)
            kind = "int" if is_rsub else m.group(2)
            wide = kind in ("long", "double")
            is_shift_w = wide and op in ("shl", "shr", "ushr")
            if regs:
                if mn.endswith("/2addr"):
                    if wide and len(regs) >= 2:
                        wreads.append((regs[0], regs[0] + 1))
                        if is_shift_w:
                            sreads.append(regs[1])
                        else:
                            wreads.append((regs[1], regs[1] + 1))
                    else:
                        sreads.extend(regs[0:2])
                elif "/lit" in mn or is_rsub:
                    sreads.extend(regs[1:2])
                else:
                    if wide and len(regs) >= 3:
                        wreads.append((regs[1], regs[1] + 1))
                        if is_shift_w:
                            sreads.append(regs[2])
                        else:
                            wreads.append((regs[2], regs[2] + 1))
                    else:
                        sreads.extend(regs[1:3])
                writes.append((regs[0], B_WIDE_LO if wide else B_SCALAR))
                if wide:
                    writes.append((regs[0] + 1, B_WIDE_HI))
            return writes, sreads, rreads, wreads, zreads, eqpairs, flow
        if regs:  # unknown mnemonic: never let it produce a violation
            writes.append((regs[0], B_ANY))
    return writes, sreads, rreads, wreads, zreads, eqpairs, flow


class MethodAnalyzer(object):
    """Forward dataflow register-category verifier (Scalar / Reference / Wide / Uninit) for one method.

    It mirrors what ART's class verifier checks for the corruption we care about: each use of a
    register must find the right category on EVERY path reaching it.
    """

    def __init__(self, cls, name, descriptor, is_static, registers, ins, dex_bytes=None):
        self.cls, self.name, self.registers, self.ins = cls, name, registers, ins
        self.descriptor = descriptor
        self.is_static = is_static
        self.base = registers - ins
        self.dex_bytes = dex_bytes
        self.insns = []     # (offset, file_addr, mnemonic, rest)
        self.catches = []   # (start, end, handler)
        self.payload_addr = {}
        self.violations = []

    def label(self):
        return "%s.%s (registers=%d ins=%d)" % (self.cls[1:-1].replace("/", "."), self.name, self.registers, self.ins)

    def feed(self, offset, text, file_addr=0):
        parts = text.split(" ", 1)
        mn = parts[0]
        rest = parts[1] if len(parts) > 1 else ""
        if "//" in rest and not mn.startswith("const-string"):
            rest = rest[:rest.index("//")] if not mn.startswith("invoke") else rest
        self.insns.append((int(offset, 16), file_addr, mn, rest.strip()))

    def add_catch(self, start, end, handler):
        self.catches.append((start, end, handler))

    # ---- switch payload decoding (targets are relative to the switch instruction) ----
    def _switch_targets(self, switch_off, payload_off, file_addr_of):
        data = self.dex_bytes
        fa = file_addr_of.get(payload_off)
        if data is None or fa is None:
            return []
        ident, size = struct.unpack_from("<HH", data, fa)
        if ident == 0x0100:
            first = fa + 8
            return [switch_off + struct.unpack_from("<i", data, first + 4 * k)[0] for k in range(size)]
        if ident == 0x0200:
            first = fa + 4 + 4 * size
            return [switch_off + struct.unpack_from("<i", data, first + 4 * k)[0] for k in range(size)]
        return []

    def finish(self, payload_file_addr=None):
        insns = self.insns
        n = len(insns)
        if n == 0:
            return self.violations
        regs = self.registers
        all_ones = (1 << (8 * regs)) - 1
        clear = [all_ones ^ (0xFF << (8 * r)) for r in range(regs)]
        entry = 0
        for r in range(regs):
            entry |= B_UNINIT << (8 * r)

        # entry state: parameters carry their declared categories
        reg = self.base
        if not self.is_static:
            entry = (entry & clear[reg]) | (B_REF << (8 * reg))
            reg += 1
        for cat in descriptor_arg_categories(self.descriptor[1:self.descriptor.index(")")]):
            bits = CAT_BITS[cat]
            entry = (entry & clear[reg]) | (bits << (8 * reg))
            reg += 1
            if cat == WIDE:
                entry = (entry & clear[reg]) | (B_WIDE_HI << (8 * reg))
                reg += 1

        index_of = {ins[0]: i for i, ins in enumerate(insns)}
        file_addr_of = payload_file_addr or {}
        decoded = [decode(mn, rest, off) for off, _, mn, rest in insns]
        handlers_by_idx = {}
        if self.catches:
            for i, (off, _, mn_, _) in enumerate(insns):
                if not can_throw(mn_):
                    continue
                hs = [h for (s, e, h) in self.catches if s <= off < e]
                if hs:
                    handlers_by_idx[i] = hs

        states = [None] * n
        states[0] = entry
        work = [0]
        queued = [False] * n
        queued[0] = True
        reported = set()

        def push(j, st):
            cur = states[j]
            if cur is None:
                states[j] = st
            else:
                merged = cur | st
                if merged == cur:
                    return
                states[j] = merged
            if not queued[j]:
                queued[j] = True
                work.append(j)

        while work:
            i = work.pop()
            queued[i] = False
            st = states[i]
            off, _, mn, rest = insns[i]
            writes, sreads, rreads, wreads, zreads, eqpairs, flow = decoded[i]

            def mask_of(r):
                return (st >> (8 * r)) & 0xFF

            def fmt_mask(m):
                names = []
                if m & B_SCALAR:
                    names.append("Integer")
                if m & B_REF:
                    names.append("Reference")
                if m & B_WIDE_LO:
                    names.append("WideLo")
                if m & B_WIDE_HI:
                    names.append("WideHi")
                if m & B_ZERO:
                    names.append("Zero")
                if m & B_UNINIT:
                    names.append("Uninit")
                return "|".join(names) or "Unknown"

            for r in sreads:
                m = mask_of(r) if r < regs else 0
                if m & B_ANY or (i, r, "s") in reported:
                    continue
                if m & B_REF:
                    reported.add((i, r, "s"))
                    self.violations.append(
                        "[0x%04x] %s %s: register v%d has type Reference but expected Integer" % (off, mn, rest, r))
                elif m & B_WIDE_ANY:
                    reported.add((i, r, "s"))
                    self.violations.append(
                        "[0x%04x] %s %s: register v%d has type %s but expected Integer" % (off, mn, rest, r, fmt_mask(m)))
                elif m & B_UNINIT:
                    reported.add((i, r, "s"))
                    self.violations.append(
                        "[0x%04x] %s %s: register v%d is uninitialised on some path (expected Integer)" % (off, mn, rest, r))
            for r in rreads:
                m = mask_of(r) if r < regs else 0
                if m & B_ANY or (i, r, "r") in reported:
                    continue
                if m & B_SCALAR:
                    reported.add((i, r, "r"))
                    self.violations.append(
                        "[0x%04x] %s %s: register v%d has type Integer but expected Reference" % (off, mn, rest, r))
                elif m & B_WIDE_ANY:
                    reported.add((i, r, "r"))
                    self.violations.append(
                        "[0x%04x] %s %s: register v%d has type %s but expected Reference" % (off, mn, rest, r, fmt_mask(m)))
                elif m & B_UNINIT:
                    reported.add((i, r, "r"))
                    self.violations.append(
                        "[0x%04x] %s %s: register v%d is uninitialised on some path (expected Reference)" % (off, mn, rest, r))
            for rlo, rhi in wreads:
                mlo = mask_of(rlo) if rlo < regs else 0
                mhi = mask_of(rhi) if rhi < regs else 0
                if (mlo & B_ANY) or (mhi & B_ANY) or (i, rlo, "w") in reported:
                    continue
                if (mlo & ~B_WIDE_LO) or (mhi & ~B_WIDE_HI):
                    reported.add((i, rlo, "w"))
                    self.violations.append(
                        "[0x%04x] %s %s: register pair (v%d, v%d) has types (%s, %s) but expected (WideLo, WideHi)"
                        % (off, mn, rest, rlo, rhi, fmt_mask(mlo), fmt_mask(mhi)))
            for r in zreads:
                m = mask_of(r) if r < regs else 0
                if not (m & B_ANY) and (i, r, "z") not in reported:
                    if (m & (B_UNINIT | B_WIDE_ANY)) or ((m & B_SCALAR) and (m & B_REF)):
                        reported.add((i, r, "z"))
                        self.violations.append(
                            "[0x%04x] %s %s: register v%d has type %s (invalid for %s)"
                            % (off, mn, rest, r, fmt_mask(m), mn))
                if i + 1 < n and (i, r, "z8") not in reported:
                    _, nsreads, nrreads, nwreads, _, _, _ = decoded[i + 1]
                    next_reads = list(nsreads) + list(nrreads) + [x for pair in nwreads for x in pair]
                    trunc_hit = next((nr for nr in next_reads if nr >= 256 and (nr & 0xFF) == r), None)
                    if trunc_hit is not None:
                        reported.add((i, r, "z8"))
                        self.violations.append(
                            "[0x%04x] %s %s: 8-bit register v%d looks like truncated v%d (read on fallthrough [0x%04x])"
                            % (off, mn, rest, r, trunc_hit, insns[i + 1][0]))
            for r0, r1 in eqpairs:
                m0 = mask_of(r0) if r0 < regs else 0
                m1 = mask_of(r1) if r1 < regs else 0
                if (m0 & B_ANY) or (m1 & B_ANY) or (i, r0, "eq") in reported:
                    continue
                both_s = not (m0 & ~(B_SCALAR | B_ZERO)) and not (m1 & ~(B_SCALAR | B_ZERO))
                both_r = not (m0 & ~(B_REF | B_ZERO)) and not (m1 & ~(B_REF | B_ZERO))
                if not (both_s or both_r):
                    reported.add((i, r0, "eq"))
                    self.violations.append(
                        "[0x%04x] %s %s: incompatible types v%d=%s, v%d=%s for %s"
                        % (off, mn, rest, r0, fmt_mask(m0), r1, fmt_mask(m1), mn))

            # exception edges use the state BEFORE the instruction executes
            for h in handlers_by_idx.get(i, ()):
                j = index_of.get(h)
                if j is not None:
                    push(j, st)

            out = st
            for r, bits in writes:
                if r < regs:
                    out = (out & clear[r]) | (bits << (8 * r))

            kind = flow[0] if flow else None
            if kind == "end":
                continue
            if kind == "goto":
                j = index_of.get(flow[1])
                if j is not None:
                    push(j, out)
                continue
            if kind == "if":
                j = index_of.get(flow[1])
                if j is not None:
                    push(j, out)
            elif kind == "switch":
                for t in self._switch_targets(off, flow[1], file_addr_of):
                    j = index_of.get(t)
                    if j is not None:
                        push(j, out)
            if i + 1 < n:
                push(i + 1, out)
        return self.violations


_HDR_CLASS = b"    #"
_P_NAME = b"      name          :"
_P_TYPE = b"      type          :"
_P_ACCESS = b"      access        :"
_P_REGS = b"      registers     :"
_P_INS = b"      ins           :"
_P_INSNS = b"      insns size    :"
_P_CATCHES = b"      catches       :"
_RANGE_RE = re.compile(r"^\s+0x([0-9a-f]+) - 0x([0-9a-f]+)$")
_HANDLER_RE = re.compile(r"^\s+.* -> 0x([0-9a-f]+)$")


MIN_REGISTERS = 256  # D8 truncation only happens at >= 256 registers; lower it (--min-registers) to stress-test the analyzer


def scan_dexdump_stream(lines, dex_bytes=None, min_registers=None):
    """Consume `dexdump -d` byte lines; return (violations, methods_checked, max_registers)."""
    if min_registers is None:
        min_registers = MIN_REGISTERS
    cls = name = typ = ""
    is_static = False
    regs = ins = 0
    analyzer = None
    in_catches = False
    cur_ranges = []
    payload_file_addr = {}
    violations = []
    checked = 0
    max_regs = 0

    def close():
        nonlocal analyzer, checked
        found = analyzer.finish(payload_file_addr)
        checked += 1
        for v in found:
            violations.append((analyzer.label(), v))
        analyzer = None

    for raw in lines:
        if analyzer is not None:
            first = raw[:1]
            if first != b"" and first in b"0123456789abcdef" and not in_catches:
                bar = raw.find(b"|")
                if bar > 0:
                    rest = raw[bar + 1:].decode("utf-8", "replace").rstrip()
                    if len(rest) > 6 and rest[4] == ":":
                        file_addr = int(raw[:raw.index(b":")], 16)
                        code_off = int(rest[:4], 16)
                        body = rest[6:]
                        mnem = body.split(" ", 1)[0]
                        if mnem.endswith("-data") or mnem == "array-data" or mnem.endswith("-payload"):
                            payload_file_addr[code_off] = file_addr
                        else:
                            analyzer.feed(rest[:4], body, file_addr)
                continue
            if raw.startswith(_P_CATCHES):
                in_catches = True
                continue
            if in_catches and raw.startswith(b"        "):
                line = raw.decode("utf-8", "replace").rstrip()
                m = _RANGE_RE.match(line)
                if m:
                    cur_ranges = [int(m.group(1), 16), int(m.group(2), 16)]
                else:
                    m = _HANDLER_RE.match(line)
                    if m and len(cur_ranges) == 2:
                        analyzer.add_catch(cur_ranges[0], cur_ranges[1], int(m.group(1), 16))
                continue
            close()
            in_catches = False
            cur_ranges = []
        if raw.startswith(_HDR_CLASS):
            idx = raw.find(b"(in L")
            if idx >= 0:
                cls = raw[idx + 4:].split(b")")[0].decode("utf-8", "replace")
                name = typ = ""
                is_static = False
                regs = ins = 0
        elif raw.startswith(_P_NAME):
            name = raw.split(b"'")[1].decode("utf-8", "replace")
        elif raw.startswith(_P_TYPE):
            typ = raw.split(b"'")[1].decode("utf-8", "replace")
        elif raw.startswith(_P_ACCESS):
            is_static = b"STATIC" in raw
        elif raw.startswith(_P_REGS):
            regs = int(raw.split(b":")[1])
        elif raw.startswith(_P_INS):
            ins = int(raw.split(b":")[1])
        elif raw.startswith(_P_INSNS):
            if regs >= min_registers and cls.startswith(LINDO_DEX_PREFIX) and typ.startswith("("):
                analyzer = MethodAnalyzer(cls, name, typ, is_static, regs, ins, dex_bytes)
                payload_file_addr = {}
                in_catches = False
                cur_ranges = []
                if regs > max_regs:
                    max_regs = regs
    if analyzer is not None:
        close()
    return violations, checked, max_regs


def _scan_dex_file(args):
    dexdump, dex_path, min_registers = args
    env = dict(os.environ, LC_ALL="C")
    with open(dex_path, "rb") as fh:
        dex_bytes = fh.read()
    proc = subprocess.Popen([dexdump, "-d", dex_path], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, env=env)
    try:
        result = scan_dexdump_stream(proc.stdout, dex_bytes, min_registers)
    finally:
        proc.stdout.close()
        proc.wait()
    return os.path.basename(dex_path), result


def find_dexdump():
    found = shutil.which("dexdump")
    if found:
        return found
    roots = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"),
             os.path.expanduser("~/Library/Android/sdk"), os.path.expanduser("~/Android/Sdk")]
    candidates = []
    for sdk in roots:
        if sdk:
            candidates.extend(glob.glob(os.path.join(sdk, "build-tools", "*", "dexdump")))

    def version_key(path):
        ver = os.path.basename(os.path.dirname(path))
        return [int(p) if p.isdigit() else 0 for p in re.split(r"[.\-]", ver)]

    return max(candidates, key=version_key) if candidates else None


def dex_scan(apk, dexdump, min_registers=None):
    started = time.time()
    tmp = tempfile.mkdtemp(prefix="lindo-dex-")
    try:
        with zipfile.ZipFile(apk) as zf:
            names = sorted(n for n in zf.namelist() if re.fullmatch(r"classes\d*\.dex", n))
            if not names:
                print("[dex] FAIL: %s contains no classes*.dex" % apk)
                return False
            for n in names:
                zf.extract(n, tmp)
        jobs = [(dexdump, os.path.join(tmp, n), min_registers) for n in names]
        workers = max(1, min(len(jobs), os.cpu_count() or 1))
        with concurrent.futures.ProcessPoolExecutor(max_workers=workers) as pool:
            results = list(pool.map(_scan_dex_file, jobs))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    violations = []
    checked = max_regs = 0
    for _, (v, c, mr) in results:
        violations.extend(v)
        checked += c
        max_regs = max(max_regs, mr)
    print("[dex] %s: inspected %d do_.linux.lindo methods with registers>=%d across %d dex files "
          "(max registers=%d) in %.1fs" % (os.path.basename(apk), checked, min_registers or MIN_REGISTERS, len(names), max_regs,
                                         time.time() - started))
    if violations:
        for label, msg in violations:
            print("[dex] FAIL: %s\n        %s" % (label, msg))
        print("[dex] These methods would be rejected by ART with a VerifyError at class-load time.")
        print("[dex] Fix: split the offending @Composable so every method stays far below 256 registers.")
        return False
    return True


# --------------------------------------------------------------------------------------------
# Self-test
# --------------------------------------------------------------------------------------------
_SYNTH_HEADER = """\
    #0              : (in Ldo_/linux/lindo/ui/SynthKt;)
      name          : '{name}'
      type          : '(Ljava/lang/String;Lkotlin/jvm/functions/Function1;Landroidx/compose/runtime/Composer;IIII)V'
      access        : 0x0019 (PUBLIC STATIC FINAL)
      code          -
      registers     : 260
      ins           : 7
      outs          : 2
      insns size    : 40 16-bit code units
"""

# params: v253=String v254=Function1 v255=Composer v256..v259=int ($changed, $changed1, ...)
_SYNTH_BAD_BODY = """\
000000: 0000                                   |0000: move-object/from16 v1, v254
000004: 0000                                   |0002: and-int/lit8 v34, v1, #int 6 // #06
000008: 0000                                   |0004: move/from16 v28, v255
00000c: 0000                                   |0006: and-int/lit8 v9, v77, #int 1 // #01
000010: 0000                                   |0008: if-eqz v1, 000c // +0004
000014: 0000                                   |000a: const/4 v1, #int 3 // #3
000018: 0000                                   |000c: add-int/lit8 v2, v1, #int 1 // #01
00001c: 0000                                   |000e: const-wide/16 v5, #int 0 // #0
000020: 0000                                   |0010: if-eqz v6, 0014 // +0004
000024: 0000                                   |0012: invoke-virtual/range {v254}, Ljava/lang/Object;.toString:()Ljava/lang/String;
000028: 0000                                   |0014: return-void
      catches       : (none)
"""

_SYNTH_TRUNC_HEADER = """\
    #1              : (in Ldo_/linux/lindo/ui/SynthKt;)
      name          : 'TruncIfEqz'
      type          : '(Ljava/lang/String;Lkotlin/jvm/functions/Function1;J)V'
      access        : 0x0019 (PUBLIC STATIC FINAL)
      code          -
      registers     : 266
      ins           : 4
      outs          : 1
      insns size    : 12 16-bit code units
"""

# params: v262=String v263=Function1 v264..v265=long
_SYNTH_TRUNC_BODY = """\
000000: 0000                                   |0000: move-wide/from16 v5, v264
000004: 0000                                   |0002: if-eqz v6, 0006 // +0004
000008: 0000                                   |0004: invoke-virtual/range {v262}, Ljava/lang/String;.length:()I
00000c: 0000                                   |0006: return-void
      catches       : (none)
"""

_SYNTH_GOOD_BODY = """\
000000: 0000                                   |0000: move-object/from16 v1, v254
000004: 0000                                   |0002: move/from16 v2, v256
000008: 0000                                   |0004: and-int/lit8 v3, v2, #int 6 // #06
00000c: 0000                                   |0006: const/4 v4, #int 0 // #0
000010: 0000                                   |0008: and-int/lit8 v5, v4, #int 1 // #01
000014: 0000                                   |000a: if-eqz v1, 000e // +0004
000018: 0000                                   |000c: const/4 v1, #int 3 // #3
00001c: 0000                                   |000e: return-void
      catches       : (none)
"""


def run_synthetic_self_test():
    def scan(name, body, header=_SYNTH_HEADER):
        text = header.format(name=name) + body
        return scan_dexdump_stream(text.encode("utf-8").splitlines(True))[0]

    bad = scan("Broken", _SYNTH_BAD_BODY)
    trunc = scan("TruncIfEqz", _SYNTH_TRUNC_BODY, header=_SYNTH_TRUNC_HEADER)
    good = scan("Fine", _SYNTH_GOOD_BODY)
    kinds = "\n".join(m for _, m in bad)
    trunc_kinds = "\n".join(m for _, m in trunc)
    ok = (
        "[0x0002] and-int/lit8 v34, v1, #int 6: register v1 has type Reference but expected Integer" in kinds
        and "[0x0004] move/from16 v28, v255: register v255 has type Reference but expected Integer" in kinds
        and "register v77 is uninitialised" in kinds
        and "[0x000c]" in kinds  # v1 is Reference on one path and Integer on the other (merge conflict)
        and "[0x0010] if-eqz v6" in kinds  # WideHi in if-eqz
        and "[0x0002] if-eqz v6" in trunc_kinds  # WideHi + truncated v262
        and "truncated v262" in trunc_kinds
        and not good
    )
    print("[self-test] synthetic broken method flagged %d violation(s); trunc method flagged %d; synthetic clean method flagged %d" % (len(bad), len(trunc), len(good)))
    if not ok:
        print("[self-test] FAIL: analyzer did not behave as expected")
        for _, m in bad + trunc + good:
            print("   ", m)
    return ok


def self_test(dexdump):
    ok = run_synthetic_self_test()
    if dexdump is None:
        print("[self-test] SKIP APK fixtures: dexdump not found")
        return ok
    if os.path.isfile(SELF_TEST_BAD) and os.path.isfile(SELF_TEST_GOOD):
        print("[self-test] known-broken build 163 (ART VerifyError on Android 16) must FAIL:")
        bad_clean = dex_scan(SELF_TEST_BAD, dexdump)
        print("[self-test] fixed build 166 must PASS:")
        good_clean = dex_scan(SELF_TEST_GOOD, dexdump)
        if bad_clean:
            print("[self-test] FAIL: the broken 1510 APK was NOT flagged")
            ok = False
        if not good_clean:
            print("[self-test] FAIL: the fixed 1800 APK was flagged")
            ok = False
    else:
        print("[self-test] SKIP APK fixtures (dl-release-1510 / dl-release-1800 APKs not present on this machine)")
    print("[self-test] %s" % ("PASS" if ok else "FAIL"))
    return ok


# --------------------------------------------------------------------------------------------
def newest_source_mtime():
    newest = 0.0
    for sub in ("commonMain", "androidMain", "desktopMain"):
        for dirpath, _, files in os.walk(os.path.join(ROOT, "composeApp/src", sub)):
            for fn in files:
                if fn.endswith(".kt"):
                    newest = max(newest, os.path.getmtime(os.path.join(dirpath, fn)))
    return newest


def main():
    ap = argparse.ArgumentParser(description="Fast JVM 64KB + Android D8 >=256-register static bytecode gate")
    ap.add_argument("--apk", help="APK to scan for D8 register truncation (default: composeApp release APK if present)")
    ap.add_argument("--require-apk", action="store_true", help="fail if there is no APK to scan")
    ap.add_argument("--skip-jvm", action="store_true")
    ap.add_argument("--skip-dex", action="store_true")
    ap.add_argument("--min-registers", type=int, default=None, help=argparse.SUPPRESS)  # analyzer stress test
    ap.add_argument("--self-test", action="store_true", help="prove the analyzer flags the known-broken build and passes the fixed one")
    args = ap.parse_args()
    started = time.time()
    dexdump = find_dexdump()

    if args.self_test:
        return 0 if self_test(dexdump) else 1

    ok = True
    if not args.skip_jvm:
        ok = jvm_scan() and ok

    if not args.skip_dex:
        apk = args.apk or (DEFAULT_APK if os.path.isfile(DEFAULT_APK) else None)
        if apk is None:
            msg = "[dex] no APK to scan (build one with `./gradlew :composeApp:assembleRelease` or pass --apk)"
            if args.require_apk:
                print(msg.replace("[dex]", "[dex] FAIL:"))
                return 2
            print(msg.replace("[dex]", "[dex] SKIP:"))
        elif not os.path.isfile(apk):
            print("[dex] FAIL: APK not found: %s" % apk)
            return 2
        elif dexdump is None:
            print("[dex] FAIL: dexdump not found (set ANDROID_HOME or install Android build-tools)")
            return 2
        else:
            if not args.apk:
                age_note = ""
                if os.path.getmtime(apk) < newest_source_mtime():
                    age_note = " (WARNING: APK is older than the newest Kotlin source - rebuild assembleRelease to validate current code)"
                print("[dex] scanning default release APK, built %s%s" % (
                    time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(os.path.getmtime(apk))), age_note))
            ok = dex_scan(apk, dexdump, args.min_registers) and ok

    print("[verify_android_bytecode] %s in %.1fs" % ("OK" if ok else "FAILED", time.time() - started))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
