#!/usr/bin/env python3
"""Fails when a github or foss APK carries anything of the auth flavor.

The auth flavor signs requests with the user's Google cookies. Its code lives in its own modules and
source set, and its strings are unreferenced outside it, so release shrinking drops them. This gate
proves both on the built APKs: no auth class or cookie vocabulary in any dex, and no auth string in
resources.arsc.

Usage: auth_isolation_gate.py [--dex-only] APK...
  --dex-only  skip the resources check, for debug APKs, which keep unreferenced resources.
"""

import sys
import zipfile

DEX_MARKERS = [
    b"Lio/github/aedev/flow/auth/",
    b"SAPISID",
    b"__Secure-3PAPISID",
    b"accounts.google.com/ServiceLogin",
    b"FEwhat_to_watch",
]

RESOURCE_MARKERS = [
    "auth_sign_in_title",
    "auth_risk_body",
    "Sign in with YouTube",
]


def encodings(text):
    return [text.encode("utf-8"), text.encode("utf-16-le")]


def findings(apk_path, dex_only):
    found = []
    with zipfile.ZipFile(apk_path) as apk:
        for name in apk.namelist():
            if name.endswith(".dex"):
                data = apk.read(name)
                found += [f"{name}: {marker.decode()}" for marker in DEX_MARKERS if marker in data]
            elif name == "resources.arsc" and not dex_only:
                data = apk.read(name)
                found += [f"{name}: {marker}" for marker in RESOURCE_MARKERS if any(e in data for e in encodings(marker))]
    return found


def main(argv):
    dex_only = "--dex-only" in argv
    apks = [arg for arg in argv if not arg.startswith("--")]
    if not apks:
        print(__doc__)
        return 2
    failed = False
    for apk in apks:
        hits = findings(apk, dex_only)
        if hits:
            failed = True
            print(f"FAIL {apk}")
            for hit in hits:
                print(f"  {hit}")
        else:
            print(f"ok   {apk}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
