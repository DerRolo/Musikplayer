#!/usr/bin/env python3
"""Prüfskript für den Musikplayer – vor jeder Auslieferung ausführen:  python tools/pruefen.py  (mit --strikt werden auch Hinweise zu Fehlern).

Prüft (ohne Android-Build, nur mit Python):
  1. Klammern in allen Kotlin-Dateien ausgeglichen
  2. Verbotene Scroll-Bausteine ohne Begründung (AI_RULES 0): LazyColumn, LazyRow, LazyVerticalGrid, verticalScroll, horizontalScroll
  3. CHANGELOG.md: oberster Abschnitt „## Update N · TT.MM.JJJJ“, Zeilen beginnen mit + * ! -
  4. ROADMAP.md hat einen Eintrag für das oberste Update
  5. Hartcodierte Texte zählen (Info; Ziel: Deutsch/Englisch über Strings-Dateien)
  6. Wenn ein Kotlin-Compiler (kotlinc) da ist: Tests der Warteschlangen-Regeln (tools/tests)
"""
import pathlib, re, shutil, subprocess, sys, tempfile

root = pathlib.Path(__file__).resolve().parent.parent
strikt = "--strikt" in sys.argv
fehler, hinweise = [], []
kt = sorted(p for p in root.rglob("*.kt") if "build" not in p.parts and ".git" not in p.parts and "tests" not in p.parts)
rel = lambda p: p.relative_to(root).as_posix()

def ohne_strings_und_kommentare(s):
    s = re.sub(r"'(\\.|[^'\\\n])'", "''", s)          # Zeichen wie '"' zuerst
    s = re.sub(r'\$\{[^{}]*\}', '', s)                     # Vorlagen ${…} (können eigene Anführungszeichen haben)
    s = re.sub(r'"""[\s\S]*?"""', '""', s)
    s = re.sub(r'"(\\.|[^"\\\n])*"', '""', s)
    s = re.sub(r"/\*[\s\S]*?\*/", "", s)
    return re.sub(r"//[^\n]*", "", s)

# 1. Klammern
for p in kt:
    s = ohne_strings_und_kommentare(p.read_text(encoding="utf-8", errors="replace"))
    for a, b in ("{}", "()", "[]"):
        if s.count(a) != s.count(b):
            fehler.append(f"Klammern {a}{b} passen nicht in {rel(p)} ({s.count(a)} auf, {s.count(b)} zu)")

# 2. Scroll-Bausteine
TOK = re.compile(r"\b(LazyColumn|LazyRow|LazyVerticalGrid|verticalScroll|horizontalScroll)\b")
treffer = {}
for p in kt:
    if p.name in ("ScrollUi.kt", "Fein.kt"):  # hier stehen die gemeinsamen Bausteine selbst
        continue
    for n, z in enumerate(p.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
        t = z.strip()
        if t.startswith(("import ", "//", "*", "/*")) or "ohne-Balken" in z or not TOK.search(z):
            continue
        treffer.setdefault(rel(p), []).append(n)
if treffer:
    n = sum(len(v) for v in treffer.values())
    hinweise.append(f"{n} Stelle(n) mit nacktem Scroll-Baustein ohne „// ohne-Balken: Grund“ in {len(treffer)} Datei(en) – jede ersetzen oder begründen:")
    for f, zl in treffer.items():
        hinweise.append(f"    {f}: Zeile {', '.join(map(str, zl[:8]))}{' …' if len(zl) > 8 else ''}")

# 3. CHANGELOG
cl = root / "app/src/main/assets/CHANGELOG.md"
top_nr = None
if cl.exists():
    txt = cl.read_text(encoding="utf-8")
    m = re.search(r"^## Update (\d+) · \d{2}\.\d{2}\.\d{4}\s*$", txt, re.M)
    if not m:
        fehler.append("CHANGELOG.md: kein Abschnitt „## Update N · TT.MM.JJJJ“ gefunden")
    else:
        top_nr = int(m.group(1))
        rest = txt[m.end():]
        nxt = re.search(r"^## ", rest, re.M)
        for z in (rest[:nxt.start()] if nxt else rest).splitlines():
            if z.strip() and not z.startswith(("+", "*", "!", "-")):
                fehler.append(f"CHANGELOG.md: Zeile im obersten Abschnitt beginnt nicht mit + * ! -: {z[:60]}")
else:
    fehler.append("app/src/main/assets/CHANGELOG.md fehlt")

# 4. ROADMAP
rm = root / "ROADMAP.md"
if rm.exists() and top_nr is not None:
    ok = False
    for m in re.finditer(r"^## Update (\d+)(?:\s*[–-]\s*(\d+))?", rm.read_text(encoding="utf-8"), re.M):
        lo, hi = int(m.group(1)), int(m.group(2) or m.group(1))
        ok = ok or lo <= top_nr <= hi
    if not ok:
        fehler.append(f"ROADMAP.md hat keinen Eintrag für Update {top_nr} (wird bei jedem Update mitgepflegt)")

# 5. Hartcodierte Texte (Info)
lit = set()
for p in kt:
    for z in p.read_text(encoding="utf-8", errors="replace").splitlines():
        if z.strip().startswith(("//", "*", "/*")) or re.search(r"AppLog|Log\.|TransferLog", z):
            continue
        lit.update(re.findall(r'"([A-ZÄÖÜ][^"$\\]{3,})"', z))
res = list((root / "app/src/main/res").glob("values-*/strings.xml"))
hinweise.append(f"{len(lit)} verschiedene Texte stehen fest im Code; Sprachen in Strings-Dateien: {1 + len(res)} (Ziel: Deutsch + Englisch)")

# 6. Tests der Warteschlangen-Regeln
kc = shutil.which("kotlinc")
test = root / "tools/tests/QueueBlockTest.kt"
qb = root / "desktop/src/main/kotlin/de/musikplayer/desktop/QueueBlock.kt"
if kc and test.exists() and qb.exists():
    with tempfile.TemporaryDirectory() as d:
        jar = pathlib.Path(d) / "t.jar"
        c = subprocess.run([kc, str(qb), str(test), "-include-runtime", "-d", str(jar)], capture_output=True, text=True)
        if c.returncode != 0:
            fehler.append("Warteschlangen-Test lässt sich nicht übersetzen:\n" + c.stderr[-600:])
        else:
            r = subprocess.run(["java", "-jar", str(jar)], capture_output=True, text=True)
            print("Warteschlangen-Test:", r.stdout.strip().splitlines()[-1] if r.stdout.strip() else "keine Ausgabe")
            if r.returncode != 0:
                fehler.append("Warteschlangen-Test meldet Fehler:\n" + r.stdout[-800:])
else:
    hinweise.append("Warteschlangen-Test übersprungen (kein kotlinc gefunden)")

for h in hinweise: print("Hinweis:", h)
for f in fehler: print("FEHLER:", f)
if strikt: fehler += hinweise
print("\nErgebnis:", "FEHLER" if fehler else "alles in Ordnung")
sys.exit(1 if fehler else 0)
