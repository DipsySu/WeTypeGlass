"""Exercise trial colour history on a fresh development install in an Android emulator."""
import argparse
import re
import subprocess
import time
from xml.etree import ElementTree

PACKAGE = "io.github.wetypeglass"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial", help="adb emulator serial, e.g. emulator-5554")
    args = parser.parse_args()

    def shell(*command):
        return subprocess.check_output(["adb", "-s", args.serial, "shell", *command],
                                       encoding="utf-8", timeout=20).strip()

    if not re.fullmatch(r"emulator-\d+", args.serial) or shell("getprop", "ro.kernel.qemu") != "1":
        parser.error("use a disposable emulator with a fresh development build")
    shell("am", "start", "-W", "-n", PACKAGE + "/.SettingsActivity")

    def screen():
        raw = shell("uiautomator dump /proc/self/fd/1 2>/dev/null | cat")
        tree = ElementTree.fromstring(raw[:raw.index("</hierarchy>") + len("</hierarchy>")])
        return {(n.get("text") or n.get("content-desc")): n for n in tree.iter("node")
                if n.get("package") == PACKAGE and n.get("clickable") == "true"}

    def tap(rows, label):
        bounds = list(map(int, re.findall(r"-?\d+", rows[label].get("bounds"))))
        left, top, right, bottom = bounds
        if left >= right or top >= bottom or rows[label].get("enabled") != "true":
            raise AssertionError("control not accessible: " + label)
        shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))
        time.sleep(0.5)
        return screen()

    def check(rows, label):
        if label not in rows or rows[label].get("selected") != "true":
            raise AssertionError("expected selected control: " + label)

    def recent(rows):
        return [label for label in rows if label and label.startswith("最近使用的")]

    def round_trip(rows, profile, first, second, other):
        rows = tap(rows, first)
        before = {name: rows[name].get("bounds") for name in ("渐变", "最近使用的" + first)}
        if recent(rows) != ["最近使用的" + first]:
            raise AssertionError("start with fresh app data, one new colour per profile")
        rows = tap(rows, "试打")
        check(rows, first)
        rows = tap(rows, second)
        check(rows, second)
        rows = tap(rows, first)
        check(rows, first)
        rows = tap(rows, "关闭")
        check(rows, "渐变")
        check(rows, profile + "用 " + first)
        if other not in rows or recent(rows) != ["最近使用的" + first, "最近使用的" + second]:
            raise AssertionError("stale recent colours or cross-profile change: " + str(recent(rows)))
        if any(rows[name].get("bounds") != bounds for name, bounds in before.items()):
            raise AssertionError("returning from trial moved the gradient controls")
        print("Passed:", profile, first, second, first)
        return rows

    rows = tap(screen(), "渐变")
    rows = round_trip(rows, "浅色", "香槟", "抹茶", "深色用 原色")
    rows = round_trip(tap(rows, "深色用 原色"), "深色", "抹茶", "香槟", "浅色用 香槟")
    rows = tap(rows, "浅色用 香槟")
    if recent(rows) != ["最近使用的香槟", "最近使用的抹茶"]:
        raise AssertionError("dark trial changed the light profile history")

    # Exercise a real four-stop draft. Switching from a fixed endpoint to
    # an editable stop must not move the controls under the user's finger.
    rows = tap(rows, "自定义")
    rows = tap(rows, "自定义渐变，调配双色或多色")
    rows = tap(rows, "多色")
    rows = tap(rows, "添加色点")
    anchors = ("0%", "25%", "50%", "100%", "添加色点", "删除色点", "使用渐变")
    bounds = [rows[key].get("bounds") for key in anchors]
    for stop in ("0%", "50%", "100%", "25%"):
        rows = tap(rows, stop)
        check(rows, stop)
        if bounds != [rows[key].get("bounds") for key in anchors]:
            raise AssertionError("selecting " + stop + " moved the gradient editor")
        movable = stop in ("25%", "50%")
        if (rows["删除色点"].get("enabled") == "true") != movable:
            raise AssertionError("incorrect endpoint protection: " + stop)
    rows = tap(rows, "使用渐变")
    check(rows, "浅色用 4 色")
    signature = recent(rows)[0]
    if not signature.startswith("最近使用的多色渐变，4 个色点") or "25% 处色相" not in signature:
        raise AssertionError("incomplete gradient description")
    rows = tap(rows, "试打")
    check(rows, "4 色")
    rows = tap(rows, "紫藤")
    check(rows, "紫藤")
    rows = tap(rows, "4 色")
    check(rows, "4 色")
    rows = tap(rows, "关闭")
    check(rows, "浅色用 4 色")
    if "深色用 抹茶" not in rows or recent(rows)[:2] != [signature, "最近使用的紫藤"]:
        raise AssertionError("trial lost the custom stops or overwrote the other appearance")
    print("Passed: fixed endpoints, four-stop editor geometry and trial restoration")


if __name__ == "__main__":
    main()
