#!/usr/bin/env python3
"""Every search pattern in the app's code, tried with ICU, the pattern engine of Android.

Java on a computer accepts patterns that Android refuses (a closing } without a backslash), so the other tests
pass and the phone closes the app (28 Dec 2026, Anki reviews). Needs only Python and the system's ICU library.
"""
import ctypes, ctypes.util, pathlib, re, sys

SRC = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/java"
CALL = re.compile(r"(?:\bPattern\.(?:compile|matches)|\.(?:replaceAll|replaceFirst|matches|split|useDelimiter))\s*\(")
TOKEN = re.compile(r'"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|//[^\n]*|/\*.*?\*/|[\w.]+|\s+|.', re.S)
CONST = re.compile(r"\bString\s+(\w+)\s*=\s*(?=[\"\w(])")
TABLE = re.compile(r"\brules\s*\(\s*(?=\")")             # OldSpell: language, pattern, replacement, pattern, replacement ...


def icu():
    # asked of the system: a search through /usr/lib follows links in circles on GitHub's computers and never ends
    name = ctypes.util.find_library("icui18n")
    if name:
        lib, n = ctypes.CDLL(name), name.split(".so.")[1].split(".")[0]
        f = getattr(lib, "uregex_open_" + n)
        f.restype = ctypes.c_void_p
        f.argtypes = [ctypes.c_char_p, ctypes.c_int32, ctypes.c_uint32, ctypes.c_void_p, ctypes.POINTER(ctypes.c_int)]
        close = getattr(lib, "uregex_close_" + n)
        close.argtypes = [ctypes.c_void_p]

        def bad(pattern):
            b = pattern.encode("utf-16-le", "surrogatepass")
            err = ctypes.c_int(0)
            h = f(b + b"\0\0", len(b) // 2, 0, None, ctypes.byref(err))
            if h:
                close(h)
            return err.value > 0
        return bad
    sys.exit("patterns.py: the ICU library (libicu) is missing")


def text(lit):
    """What a Java string literal says."""
    one = {"n": "\n", "t": "\t", "r": "\r", "b": "\b", "f": "\f", "s": " ", "0": "\0"}
    return re.sub(r"\\(u+([0-9a-fA-F]{4})|.)", lambda m: chr(int(m[2], 16)) if m[2] else one.get(m[1], m[1]), lit[1:-1])


def argument(src, at):
    """The tokens of an expression from AT to the , ; or ) that ends it."""
    out, deep = [], 0
    for m in TOKEN.finditer(src, at):
        t = m[0]
        if t.isspace() or t.startswith(("//", "/*")):
            continue
        if deep == 0 and t in ",;)":
            break
        deep += (t in "([{") - (t in ")]}")
        out.append(t)
    return out


def group(toks, i):
    """Where the bracket that opens at I ends."""
    deep = 0
    for k in range(i, len(toks)):
        deep += (toks[k] in "([{") - (toks[k] in ")]}")
        if deep == 0:
            return k + 1
    return len(toks)


def value(toks, consts, seen=()):
    """The text of "a" + B + c: a constant with its text, whatever is known only while the app runs as an x."""
    out, i = "", 0
    while i < len(toks):
        t, name = toks[i], toks[i].split(".")[-1]
        call = i + 1 < len(toks) and toks[i + 1] == "("
        if t.startswith('"'):
            out += text(t)
        elif t == "String.join" and call:
            end = group(toks, i + 1)
            parts, cur, deep = [], [], 0
            for x in toks[i + 2:end - 1]:
                deep += (x in "([{") - (x in ")]}")
                if x == "," and deep == 0:
                    parts.append(cur)
                    cur = []
                else:
                    cur.append(x)
            parts = [value(q, consts, seen) for q in parts + [cur]]
            out += parts[0].join(parts[1:])
            i = end
            continue
        elif t[0] == "." or t == "[":                           # .replace(...), .toString(), all[i]
            i = group(toks, i + 1) if call else group(toks, i) if t == "[" else i + 1
            continue
        elif t in "+()":
            pass
        elif call:
            out += r"\Qx\E" if name == "quote" else "x"
            i = group(toks, i + 1)
            continue
        elif name in consts and t not in seen:
            out += value(consts[name], consts, seen + (t,))
        else:
            out += "x"
        i += 1
    return out


def choices(toks):
    """a ? b : c gives b and c."""
    if "?" not in toks:
        return [toks]
    k = toks.index("?")
    c = toks.index(":", k)
    return [toks[k + 1:c], toks[c + 1:]]


def main():
    bad, wrong, n = icu(), [], 0
    # the two that closed the app; if ICU takes them here, this check says nothing about Android
    assert bad(r"\{\{c\d+::(.*?)(::[^}]*)?}}") and bad(r"(?U)\s") and not bad(r"\{a\}\p{L}"), "this ICU does not answer as Android's"
    for p in sorted(SRC.rglob("*.java")):
        src = p.read_text(encoding="utf-8")
        consts = {m[1]: argument(src, m.end()) for m in CONST.finditer(src)}
        found = [(m.start(), argument(src, m.end())) for m in CALL.finditer(src)]
        for m in TABLE.finditer(src):
            toks = [t for t in argument(src, src.index("(", m.start())) if t.startswith('"')]
            found += [(m.start(), [t]) for t in toks[1::2]]
        for at, toks in found:
            for part in choices(toks):
                v = value(part, consts)
                if not v:                                       # split(""): Android takes it, this way of asking ICU does not
                    continue
                n += 1
                if bad(v):
                    wrong.append("%s:%d: %s" % (p.name, src.count("\n", 0, at) + 1, v))
    for w in wrong:
        print("FAIL Android refuses the pattern in", w)
    print(n, "patterns tried with Android's engine,", len(wrong), "refused")
    return 1 if wrong else 0


if __name__ == "__main__":
    sys.exit(main())
