"""Ready-made documents and file checks for scripts in the sandbox: from handdocs import invoice, letter, cv, report"""
import datetime, os, re
from decimal import Decimal, ROUND_HALF_UP

FONTS = "/system/fonts"
BLUE, GREY, LIGHT = (31, 78, 95), (110, 110, 110), (238, 243, 245)
RTL = re.compile("[\u0590-\u08ff\ufb1d-\ufefc]")


def _pdf():
    from fpdf import FPDF

    class Doc(FPDF):
        def footer(self):
            # Not through put(), which starts a new page when it is this far down.
            self.set_y(-13)
            self.set_font("Helvetica", "", 9)
            self.set_text_color(*GREY)
            self.cell(0, 5, str(self.page_no()), align="C")

        def face(self, text, size, bold):
            try:
                text.encode("latin-1")
                self.set_font("Helvetica", "B" if bold else "", size)
            except UnicodeEncodeError:
                if "dejavu" not in self.fonts:
                    import matplotlib
                    d = os.path.join(matplotlib.get_data_path(), "fonts", "ttf")
                    self.add_font("dejavu", "", os.path.join(d, "DejaVuSans.ttf"))
                    self.add_font("dejavu", "B", os.path.join(d, "DejaVuSans-Bold.ttf"))
                    # The phone's own font has the Urdu letters that this one lacks.
                    for style, name in (("", "Regular"), ("B", "Bold")):
                        p = os.path.join(FONTS, "NotoNaskhArabic-%s.ttf" % name)
                        if os.path.exists(p): self.add_font("naskh", style, p)
                    if "naskh" in self.fonts: self.set_fallback_fonts(["naskh"], exact_match=False)
                self.set_font("dejavu", "B" if bold else "", size)

        def lines(self, text, width):
            """Wrapped before letters are joined and reordered, so right-to-left text keeps its line order."""
            out = []
            for part in str(text).split("\n"):
                line = ""
                for w in part.split():
                    while self.get_string_width(w) > width and len(w) > 1:
                        n = len(w)
                        while n > 1 and self.get_string_width(w[:n]) > width: n -= 1
                        if line: out.append(line); line = ""
                        out.append(w[:n]); w = w[n:]
                    if line and self.get_string_width(line + " " + w) > width: out.append(line); line = w
                    else: line = (line + " " + w).strip()
                out.append(line)
            return out

        def put(self, text, size=10.5, bold=False, color=(30, 30, 30), align=None, width=None, x=None, fill=False, gap=0):
            text = clean(text)
            self.face(text, size, bold)
            self.set_text_color(*color)
            x = self.l_margin if x is None else x
            width = width or self.w - self.r_margin - x
            rtl, h = bool(RTL.search(text)), size * 0.5
            for l in self.lines(text, width - 2):
                if self.get_y() + h > self.h - 18 and self.auto_page_break: self.add_page(); self.face(text, size, bold); self.set_text_color(*color)
                self.set_x(x)
                self.cell(width, h, shape(l) if rtl else l, align=align or ("R" if rtl else "L"), fill=fill, new_x="LMARGIN", new_y="NEXT")
            if gap: self.ln(gap)

        def table(self, head, rows, widths, right=()):
            total = self.w - self.l_margin - self.r_margin
            widths = [w * total / sum(widths) for w in widths]
            def row(cells, bold, back, color):
                self.face("".join(map(str, cells)), 10, bold)
                parts = []
                for c, w in zip(cells, widths):
                    self.face(clean(c), 10, bold)
                    parts.append(self.lines(clean(c), w - 4))
                h = max(len(p) for p in parts) * 5.2 + 3.6
                if self.get_y() + h > self.h - 20: self.add_page()
                y, x = self.get_y(), self.l_margin
                if back: self.set_fill_color(*back); self.rect(x, y, total, h, "F")
                for i, (p, w) in enumerate(zip(parts, widths)):
                    self.set_y(y + 1.8)
                    self.set_auto_page_break(False)
                    self.put("\n".join(p), 10, bold, color, "R" if i in right else None, w - 2, x + 1)
                    self.set_auto_page_break(True, 18)
                    x += w
                self.set_y(y + h)
                self.set_draw_color(210, 210, 210)
                self.line(self.l_margin, y + h, self.l_margin + total, y + h)
            row(head, True, BLUE, (255, 255, 255))
            for i, r in enumerate(rows): row(r, False, LIGHT if i % 2 else None, (30, 30, 30))

    d = Doc()
    d.set_margins(18, 16, 18)
    d.set_auto_page_break(True, 18)
    d.add_page()
    return d


def clean(s): return str("" if s is None else s).replace("\u2013", "-").replace("\u2014", "-").replace("\u2018", "'").replace("\u2019", "'").replace("\u201c", '"').replace("\u201d", '"').replace("\u2022", "-").replace("\u00a0", " ")


def shape(s):
    import arabic_reshaper
    from bidi.algorithm import get_display
    return get_display(arabic_reshaper.reshape(s))


def number(v):
    v = Decimal(re.sub(r"[^\d.\-]", "", str(v)) or "0")
    return v


def money(v, currency=""):
    v = v.quantize(Decimal("0.01"), ROUND_HALF_UP)
    s = "{:,.2f}".format(v)
    return (currency + " " + s).strip()


def _today(): return datetime.date.today().strftime("%d %B %Y")
def _block(v): return "\n".join(map(str, v)) if isinstance(v, (list, tuple)) else str(v or "")


def invoice(path, seller, buyer, items, currency="", number_="", date="", due="", tax_percent=0, discount=0, notes="", payment="", title="INVOICE", sample=False, **more):
    """items: (description, quantity, unit price). seller and buyer: text or a list of lines. title="QUOTATION" makes a quotation. Returns the total."""
    number_ = more.pop("number", number_)
    if more: raise TypeError("invoice() does not know: " + ", ".join(more))
    if not items: raise ValueError("an invoice needs at least one item")
    rows, subtotal = [], Decimal(0)
    for i, it in enumerate(items, 1):
        name, qty, price = (it["description"], it["quantity"], it["price"]) if isinstance(it, dict) else it
        qty, price = number(qty), number(price)
        amount = (qty * price).quantize(Decimal("0.01"), ROUND_HALF_UP)
        subtotal += amount
        rows.append((i, name, format(qty.normalize(), "f"), money(price), money(amount)))
    off = number(discount)
    tax = ((subtotal - off) * number(tax_percent) / 100).quantize(Decimal("0.01"), ROUND_HALF_UP)
    total = subtotal - off + tax
    d = _pdf()
    d.put(title, 24, True, BLUE)
    if sample: d.put("SAMPLE - example values", 10, True, (190, 60, 40))
    d.put("  |  ".join(x for x in ("No. " + str(number_) if number_ else "", "Date: " + str(date or _today()), "Due: " + str(due) if due else "") if x), 10, color=GREY, gap=6)
    y, half = d.get_y(), (d.w - 36) / 2
    ends = []
    for x, head, who in ((18, "FROM", seller), (18 + half, "TO", buyer)):
        d.set_y(y)
        d.put(head, 9, True, GREY, width=half - 4, x=x)
        lines = _block(who).split("\n")
        d.put(lines[0], 12, True, width=half - 4, x=x)
        if lines[1:]: d.put("\n".join(lines[1:]), 10, width=half - 4, x=x)
        ends.append(d.get_y())
    d.set_y(max(ends) + 7)
    d.table(("#", "Description", "Qty", "Price", "Amount"), rows, (6, 48, 11, 17, 18), (2, 3, 4))
    d.ln(4)
    sums = [("Subtotal", money(subtotal, currency))]
    if off: sums.append(("Discount", "-" + money(off, currency)))
    if tax: sums.append(("Tax %s%%" % format(number(tax_percent).normalize(), "f"), money(tax, currency)))
    sums.append(("Total", money(total, currency)))
    if d.get_y() + 8 * len(sums) > d.h - 20: d.add_page()
    for i, (a, b) in enumerate(sums):
        y, last = d.get_y(), i == len(sums) - 1
        d.put(a, 13 if last else 10.5, last, BLUE if last else (30, 30, 30), width=40, x=105)
        d.set_y(y)
        d.put(b, 13 if last else 10.5, last, BLUE if last else (30, 30, 30), "R", 47, 145, gap=1.5)
    for head, text in (("Payment", payment), ("Notes", notes)):
        if text: d.ln(5); d.put(head, 10, True, BLUE); d.put(_block(text), 10)
    d.output(path)
    return money(total, currency)


def quotation(path, seller, buyer, items, **k): return invoice(path, seller, buyer, items, title="QUOTATION", **k)


def letter(path, sender, receiver, body, subject="", date="", greeting="", closing="Kind regards,", name=""):
    d = _pdf()
    d.put(_block(sender), 10, color=GREY, align="R", gap=8)
    d.put(date or _today(), gap=6)
    d.put(_block(receiver), 11, gap=8)
    if subject: d.put(subject, 12, True, BLUE, gap=5)
    if greeting: d.put(greeting, 11, gap=4)
    for p in re.split(r"\n\s*\n", _block(body)): d.put(p, 11, gap=4)
    d.ln(4)
    d.put(closing, 11, gap=12)
    d.put(name or _block(sender).split("\n")[0], 11, True)
    d.output(path)


def cv(path, name, contact="", title="", summary="", experience=(), education=(), skills=(), more=()):
    """experience and education: (what, where, when, details). more: (heading, text)."""
    d = _pdf()
    d.put(name, 24, True, BLUE)
    if title: d.put(title, 13, color=GREY)
    if contact: d.put("  |  ".join(contact) if isinstance(contact, (list, tuple)) else contact, 10, color=GREY)
    def head(t):
        d.ln(6)
        if d.get_y() > d.h - 40: d.add_page()
        d.put(t, 12, True, BLUE)
        d.set_draw_color(*BLUE); d.line(d.l_margin, d.get_y() + 0.5, d.w - d.r_margin, d.get_y() + 0.5); d.ln(3)
    if summary: head("Profile"); d.put(summary)
    for t, entries in (("Experience", experience), ("Education", education)):
        if entries: head(t)
        for e in entries:
            what, where, when, details = (list([e] if isinstance(e, str) else e) + [""] * 4)[:4]
            y = d.get_y()
            if when: d.put(when, 9.5, color=GREY, align="R"); d.set_y(max(d.t_margin, y if d.get_y() > y else d.t_margin))
            d.put(what, 11, True, width=125)
            if where: d.put(where, 10, color=GREY)
            if details: d.put("\n".join("- " + x for x in details) if isinstance(details, (list, tuple)) else details, 10)
            d.ln(2.5)
    if skills: head("Skills"); d.put(skills if isinstance(skills, str) else ", ".join(skills))
    for t, text in more: head(t); d.put(_block(text))
    d.output(path)


def report(path, title, sections, author="", date=""):
    """sections: (heading, content), content being text, a picture's file name, a pandas table, a list of rows (the first is the header), or a list of these."""
    d = _pdf()
    d.put(title, 22, True, BLUE)
    d.put("  |  ".join(x for x in (author, date or _today()) if x), 10, color=GREY, gap=4)
    def show(c):
        if hasattr(c, "columns") and hasattr(c, "values"): c = [list(c.columns)] + [["%.2f" % v if isinstance(v, float) else v for v in r] for r in c.values.tolist()]
        if isinstance(c, str) and re.search(r"\.(png|jpe?g)$", c.lower()) and os.path.exists(c):
            from PIL import Image
            w, h = Image.open(c).size
            wide = min(d.w - 36, 150 * w / h)
            if d.get_y() + wide * h / w > d.h - 20: d.add_page()
            d.image(c, x=(d.w - wide) / 2, w=wide); d.ln(4)
        elif isinstance(c, (list, tuple)) and c and all(isinstance(r, (list, tuple)) for r in c):
            wide = [min(40, max(len(str(r[i])) for r in c if i < len(r)) + 3) for i in range(len(c[0]))]
            num = [i for i in range(len(c[0])) if all(re.fullmatch(r"[-\d.,%]+", str(r[i])) for r in c[1:])]
            d.table(c[0], c[1:], wide, num); d.ln(4)
        elif isinstance(c, (list, tuple)):
            for x in c: show(x)
        else: d.put(c, gap=3)
    for heading, content in sections:
        d.ln(4)
        if d.get_y() > d.h - 45: d.add_page()
        d.put(heading, 14, True, BLUE, gap=2)
        show(content)
    d.output(path)


def describe(path, limit=9000, first=1):
    """What a file holds, as text. Raises when it cannot be opened."""
    end, out = path.lower().rsplit(".", 1)[-1], []
    if os.path.getsize(path) == 0: raise ValueError("the file is empty")
    if end == "pdf":
        import logging, pypdf
        logging.getLogger("pypdf").setLevel(logging.ERROR)
        r = pypdf.PdfReader(path)
        if r.is_encrypted and not r.decrypt(""): raise ValueError("the PDF needs a password")
        out.append("PDF, %d page(s)" % len(r.pages))
        for i, p in enumerate(r.pages[first - 1:], first):
            t = (p.extract_text() or "").strip()
            out.append("[page %d] %s" % (i, t or ("NO TEXT, only a picture" if len(p.images) else "EMPTY PAGE")))
            if sum(map(len, out)) > limit: break
    elif end in ("xlsx", "xlsm"):
        import openpyxl
        for w in openpyxl.load_workbook(path):
            out.append("[sheet %s: %d rows, %d columns]" % (w.title, w.max_row, w.max_column))
            for row in w.iter_rows(values_only=True):
                if any(c is not None for c in row): out.append(" | ".join("" if c is None else str(c) for c in row))
                if sum(map(len, out)) > limit: break
    elif end == "docx":
        import docx
        d = docx.Document(path)
        out += ["Word document"] + [p.text for p in d.paragraphs if p.text.strip()]
        for t in d.tables: out += [" | ".join(c.text for c in r.cells) for r in t.rows]
    elif end == "pptx":
        import pptx
        for i, s in enumerate(pptx.Presentation(path).slides, 1):
            out.append("[slide %d] %s" % (i, "\n".join(x.text_frame.text for x in s.shapes if x.has_text_frame and x.text_frame.text.strip()) or "no text"))
    elif end in ("png", "jpg", "jpeg", "webp", "gif", "bmp"):
        from PIL import Image
        with Image.open(path) as im: im.load(); out.append("Picture, %d x %d pixels%s" % (*im.size, ", ONE COLOUR ONLY" if im.convert("RGB").getcolors(1) else ""))
    else:
        with open(path, encoding="utf-8", errors="replace") as f: out.append(f.read(limit))
    s = "\n".join(out)
    if end == "pdf" and re.search("[\ufb50-\ufdff\ufe70-\ufefc]", s):
        import unicodedata
        s = unicodedata.normalize("NFKC", s) + "\n(Urdu or Arabic words may be listed in reverse order here. They are correct in the PDF.)"
    return s if len(s) <= limit else s[:limit] + "\n(cut)"


EMPTY = re.compile(r"^(PDF, 0 page.*|(PDF, \d+ page\(s\)\n?)?(\[page \d+\] EMPTY PAGE\n?)+|Word document|Picture.*ONE COLOUR ONLY|(\[sheet [^\n]*\]\n?)+|)$")


def check(names, limit=1500):
    for n in names:
        try:
            s = describe(n, limit)
            print(("BROKEN %s: it is empty" % n) if EMPTY.match(s.strip()) else "OK %s: %s" % (n, s))
        except Exception as e: print("BROKEN %s: %s: %s" % (n, type(e).__name__, str(e)[:200]))
