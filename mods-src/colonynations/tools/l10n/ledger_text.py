#!/usr/bin/env python3
"""Realm Ledger localization checks (Factions spec 09, deliverable 6 and 9; docs/ledger/design.md section 23).

Two commands, run from the mod folder:

  python3 -I tools/l10n/ledger_text.py pseudo <out-dir>
      Writes a resource pack to <out-dir> whose assets/colonynations/lang/en_us.json holds a pseudo-localized copy of
      every Colony Nations string: letters swapped for accented look-alikes, the text in [brackets], and padded to about
      140% of its length (more for short strings), the usual allowance for translations longer than English. Minecraft
      loads lang files from every pack in order and a later pack's key replaces an earlier one's (ClientLanguage.loadFrom,
      NeoForge 1.21.1 patch), so with the pack enabled above the mod the game keeps English selected and shows the
      pseudo text, and anything that overflows or is cut is easy to spot. pack_format 34 is Java Edition 1.21 to 1.21.1.

  python3 -I tools/l10n/ledger_text.py check [--strict]
      Estimates the width of the Ledger's one-line texts (button labels, page and chapter titles, the breadcrumb) in
      English and in the pseudo-locale and compares them with the room the book gives them. Rows wrap (WindowLedger.fit)
      and are not checked. Exits 1 when an English text of the Ledger's own overflows; pseudo-locale overflows and other
      modules' labels are reported, and fail only with --strict.

The glyph widths below are ESTIMATES of Minecraft's default font (advance in GUI pixels including the 1-pixel gap),
written from memory, not read from the game's font: UNVERIFIED. Accented letters are counted as their base letter. The
in-game check (design section 23, pseudo pack enabled) is what counts; this check only finds the likely problems early.
"""
import json
import os
import re
import sys
import unicodedata
import xml.etree.ElementTree as ET

LANG = "src/main/resources/assets/colonynations/lang/en_us.json"
GUI = "src/main/resources/assets/colonynations/gui/ledger"
CHAPTER_JAVA = "src/main/java/com/aexm/colonynations/ledger/book/Chapter.java"

# Estimated advance widths (UNVERIFIED, see the module docstring); every other printable character counts DEFAULT.
DEFAULT = 6
WIDTHS = {
    " ": 4, "!": 2, "\"": 4, "'": 2, "(": 4, ")": 4, "*": 4, ",": 2, ".": 2, ":": 2, ";": 2, "<": 5, ">": 5,
    "@": 7, "I": 4, "[": 4, "]": 4, "`": 3, "f": 5, "i": 2, "k": 5, "l": 3, "t": 4, "{": 4, "}": 4, "|": 2, "~": 7,
}
# A placeholder (%1$s, %s, %d) is filled with a name or a number; counted as this many default-width characters.
PLACEHOLDER = 10

# Row buttons: 36 wide in both layouts at text scale 0.7 (book.xml, book_single.xml); 2 pixels of margin each side.
ROW_BUTTON = (36, 0.7)
# The page title: 160 (spread) or 156 (single) wide at scale 1; the narrower one counts. The breadcrumb: 156 at 0.6.
TITLE = (156, 1.0)
CRUMB = (156, 0.6)

# One-line labels the Ledger's own pages put on row buttons (LedgerBlock.action/link labels, HutClient, BookPages).
OWN_LABELS = [
    "colonynations.ledger.button.open", "colonynations.ledger.button.change",
    "colonynations.ledger.alerts.dismiss", "colonynations.ledger.alerts.mute", "colonynations.ledger.alerts.unmute",
    "colonynations.ledger.alerts.open", "colonynations.ledger.trackers.pin", "colonynations.ledger.trackers.unpin",
    "colonynations.ledger.huts.button", "colonynations.ledger.huts.open", "colonynations.ledger.huts.locate",
]
# Labels other modules put on Ledger buttons (spec 10's pages): reported, never failing without --strict.
OTHER_LABELS = [
    "colonynations.overhaul.ledger.buy", "colonynations.overhaul.ledger.leader.confirm",
    "colonynations.overhaul.ledger.leader.denounce", "colonynations.overhaul.ledger.decree_issue",
]

ACCENTS = dict(zip(
    "abcdeghiklmnorstuwyzABCDEGHIKLNORSTUWYZ",
    "àƀçđéğĥíķĺḿñóŕšţúŵýžÀβÇĐÉĜĤÍĶĹÑÓŔŠŢÚŴÝŽ",
))
TOKEN = re.compile(r"%(?:\d+\$)?[sd%]|§.")


def pseudo(text):
    """Accents letters outside placeholders and colour codes, then brackets and pads to about 140% of the length."""
    out = []
    pos = 0
    for m in TOKEN.finditer(text):
        out.append("".join(ACCENTS.get(c, c) for c in text[pos:m.start()]))
        out.append(m.group(0))
        pos = m.end()
    out.append("".join(ACCENTS.get(c, c) for c in text[pos:]))
    body = "".join(out)
    n = len(TOKEN.sub("", text))
    extra = max(2, round(n * (1.0 if n <= 10 else 0.4)))
    return "[" + body + " " + "~" * max(0, extra - 3) + "]"


def width(text):
    """Estimated width in GUI pixels at scale 1 (UNVERIFIED glyph widths)."""
    total = PLACEHOLDER * DEFAULT * len(re.findall(r"%(?:\d+\$)?[sd]", text))
    plain = TOKEN.sub("", text)
    for c in plain:
        base = unicodedata.normalize("NFD", c)[0]
        total += WIDTHS.get(base, DEFAULT)
    return total


# WindowLedger shrinks a button label that does not fit down to this scale (BookAccess.MIN_LABEL_SCALE).
MIN_LABEL_SCALE = 0.45


def label_scale(text, room, scale):
    """The scale the book draws a button label at (BookAccess.labelScale)."""
    w = width(text)
    if w <= 0 or w * scale <= room - 4:
        return scale
    return max(MIN_LABEL_SCALE, (room - 4) / w)


def fits(text, room, scale, button):
    s = label_scale(text, room, scale) if button else scale
    return width(text) * s <= room - 4


def load_lang():
    with open(LANG, encoding="utf-8") as f:
        return json.load(f)


def xml_labels():
    """(file, id, key, room, scale) for every one-line label in the two book layouts."""
    out = []
    for name in ("book.xml", "book_single.xml"):
        root = ET.parse(os.path.join(GUI, name)).getroot()
        for el in root.iter():
            label = el.get("label", "")
            m = re.fullmatch(r"\$\((.+)\)", label)
            if m:
                w = int(el.get("size").split()[0])
                out.append((name, el.get("id"), m.group(1), w, float(el.get("textscale", "1"))))
    return out


def chapters():
    """(numeral, title key) of every chapter, read from Chapter.java."""
    with open(CHAPTER_JAVA, encoding="utf-8") as f:
        src = f.read()
    return [(num, "colonynations.ledger.chapter." + name.lower())
            for name, num in re.findall(r"^\s*([A-Z_]+)\(\"([IVX]*)\",", src, re.M)]


def checks(lang):
    """Every check as (owner, what, key, text, room, scale)."""
    items = []
    for name, pane, key, room, scale in xml_labels():
        items.append(("own", name + " " + pane, key, lang.get(key, key), room, scale))
    for key in OWN_LABELS:
        items.append(("own", "row button", key, lang.get(key, key), *ROW_BUTTON))
    for key in OTHER_LABELS:
        if key in lang:
            items.append(("other", "row button", key, lang[key], *ROW_BUTTON))
    book = lang.get("colonynations.ledger.title", "Realm Ledger")
    for num, key in chapters():
        title = (num + ". " if num else "") + lang.get(key, key)
        items.append(("own", "chapter title", key, title, *TITLE))
        crumb = lang.get("colonynations.ledger.crumb", "%1$s > %2$s").replace("%1$s", book).replace("%2$s", title)
        items.append(("own", "breadcrumb", key, crumb, *CRUMB))
    return items


def check(strict):
    lang = load_lang()
    failed = 0
    rows = []
    for owner, what, key, text, room, scale in checks(lang):
        # A title or breadcrumb is pseudo-localized whole, as the game would draw the pseudo parts together.
        ptext = pseudo(text)
        button = what not in ("chapter title", "breadcrumb")
        en_ok = fits(text, room, scale, button)
        ps_ok = fits(ptext, room, scale, button)
        en_s = label_scale(text, room, scale) if button else scale
        ps_s = label_scale(ptext, room, scale) if button else scale
        rows.append((owner, what, key, scale, en_s, ps_s, room - 4, en_ok, ps_ok))
        if not en_ok and (owner == "own" or strict):
            failed += 1
        if not ps_ok and strict:
            failed += 1
    print("ledger text check: %d one-line texts (estimated widths, UNVERIFIED glyph table)" % len(rows))
    print("  English over its room: %d; pseudo-locale over its room: %d; labels shrunk (English, pseudo): %d, %d" % (
        sum(1 for r in rows if not r[7]), sum(1 for r in rows if not r[8]),
        sum(1 for r in rows if r[4] < r[3]), sum(1 for r in rows if r[5] < r[3])))
    for owner, what, key, scale, en_s, ps_s, room, en_ok, ps_ok in rows:
        if not en_ok or not ps_ok or ps_s < scale:
            print("  %-5s %-28s %-46s scale %.2f, English %.2f, pseudo %.2f, room %3d%s%s" % (
                owner, what, key, scale, en_s, ps_s, room,
                "" if en_ok else "  ENGLISH OVERFLOWS", "" if ps_ok else "  PSEUDO OVERFLOWS"))
    if failed:
        print("FAILED: %d text(s) overflow" % failed)
    return 1 if failed else 0


def write_pack(out):
    lang = load_lang()
    os.makedirs(os.path.join(out, "assets", "colonynations", "lang"), exist_ok=True)
    with open(os.path.join(out, "pack.mcmeta"), "w", encoding="utf-8") as f:
        json.dump({"pack": {"pack_format": 34, "description": "Colony Nations pseudo-locale (overflow test, not a translation)"}},
                  f, indent=2)
        f.write("\n")
    with open(os.path.join(out, "assets", "colonynations", "lang", "en_us.json"), "w", encoding="utf-8") as f:
        json.dump({k: pseudo(v) for k, v in sorted(lang.items())}, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("pseudo-locale pack: %d strings in %s" % (len(lang), out))
    return 0


def main(argv):
    if len(argv) >= 2 and argv[0] == "pseudo":
        return write_pack(argv[1])
    if argv and argv[0] == "check":
        return check("--strict" in argv[1:])
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
