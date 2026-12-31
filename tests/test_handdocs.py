"""Runs with the packed pure-Python libraries. Usage: test_handdocs.py <folder with the libraries>"""
import os, sys, tempfile, io, contextlib
sys.path[:0] = [os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "python"), os.path.abspath(sys.argv[1])]
import handdocs as h
# Matplotlib itself needs compiled parts; only its fonts are used here.
import types
m = types.ModuleType("matplotlib"); m.get_data_path = lambda d=os.path.abspath(sys.argv[1]): d + "/matplotlib/mpl-data"; sys.modules["matplotlib"] = m
os.chdir(tempfile.mkdtemp()); bad = 0
def ok(c, what):
    global bad
    print(("pass " if c else "FAIL ") + what); bad += not c
t = h.invoice("a.pdf", ["Ali Traders", "Lahore"], "Sara Khan", [("Laptop repair", 2, "1,500.50"), {"description": "Cable", "quantity": 3, "price": 99.99}], currency="Rs", number="7", tax_percent=10, discount=100)
s = h.describe("a.pdf")
ok(t == "Rs 3,521.07" and "3,521.07" in s, "invoice total: " + t)
ok("Ali Traders" in s and "Sara Khan" in s and "299.97" in s and "No. 7" in s, "invoice holds names, amounts and number")
h.invoice("long.pdf", "A", "B", [("Item with a rather long description number %d" % i * 3, 1, i) for i in range(1, 60)])
ok("[page 3]" in h.describe("long.pdf", 90000), "a long invoice goes over several pages")
h.invoice("ur.pdf", "علی ٹریڈرز", "سارہ خان", [("مرمت کا کام ڈیزائن", 1, 500)], currency="Rs")
ok(os.path.getsize("ur.pdf") > 5000 and "500.00" in h.describe("ur.pdf"), "Urdu invoice")
h.letter("l.pdf", "Ali\nLahore", "The Manager", "First part.\n\nSecond \u201cpart\u201d \u2013 done.", subject="Leave"); ok("Second" in h.describe("l.pdf"), "letter")
h.cv("c.pdf", "Ali Khan", ["ali@example.com"], "Engineer", "Short profile", [("Engineer", "Company", "2020-2024", ["Built it"])], skills=["Java"]); s = h.describe("c.pdf")
ok("Built it" in s and "2020-2024" in s and "Company" in s, "CV")
h.report("r.pdf", "Report", [("One", "Text"), ("Two", [["Name", "Value"], ["x", "3"]])]); ok("Value" in h.describe("r.pdf"), "report")
h.quotation("q.pdf", "A", "B", [("x", 1, 2)]); ok("QUOTATION" in h.describe("q.pdf"), "quotation")
open("bad.pdf", "w").write("nothing"); open("empty.csv", "w").close(); open("good.csv", "w").write("a,b\n1,2\n")
import openpyxl; openpyxl.Workbook().save("none.xlsx")
from fpdf import FPDF; p = FPDF(); p.add_page(); p.output("blank.pdf")
o = io.StringIO()
with contextlib.redirect_stdout(o): h.check(["a.pdf", "bad.pdf", "empty.csv", "good.csv", "none.xlsx", "blank.pdf", "missing.pdf"])
ok([l.split()[0] for l in o.getvalue().split("\n") if l.startswith(("OK", "BROKEN"))] == ["OK", "BROKEN", "BROKEN", "OK", "BROKEN", "BROKEN", "BROKEN"], "broken, empty and missing files are found")
try: h.invoice("x.pdf", "A", "B", []); ok(False, "no items")
except ValueError: ok(True, "an invoice without items is refused")
sys.exit(bad > 0)
