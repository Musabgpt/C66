"""Build an inline chart from a small, explicitly supplied numeric table."""
import csv
import io
import re
import unicodedata
from decimal import Decimal

from . import tools


def _label(value, limit):
    return isinstance(value, str) and 0 < len(value.strip()) <= limit and all(c.isprintable() for c in value.strip())


def _number(raw):
    if not raw.strip():
        return None
    digits = "".join(str(unicodedata.decimal(c)) if c.isdecimal() else c for c in raw.strip())
    digits = digits.translate(str.maketrans({"−": "-", "٫": ".", "٬": ","}))
    if len(digits) > 34 or not re.fullmatch(r"[+-]?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]+)?", digits):
        raise ValueError
    value = Decimal(digits.replace(",", ""))
    if abs(value) > 10**12 or value and (abs(value) < Decimal("1e-9") or len(value.normalize().as_tuple().digits) > 15):
        raise ValueError
    return format(value, "f")


def build(kind, title, table):
    ar = bool(re.search(r"[\u0600-\u06ff]", str(title) + str(table)[:300]))

    def reject(en, arabic):
        raise tools.ToolError(arabic if ar else en)

    if kind not in ("bar", "line") or not _label(title, 100):
        reject("Choose bar or line and a title of up to 100 characters.", "اختر خطًا أو أعمدة وعنوانًا لا يتجاوز 100 حرف.")
    if not isinstance(table, str) or len(table) > 12000:
        reject("The table must fit within 12,000 characters.", "الحد الأقصى للجدول ١٢٬٠٠٠ حرف.")
    source = table.strip("\r\n").lstrip("\ufeff")
    # Try the actual CSV reader for each separator, including quoted column names.
    for delimiter in ("\t", ",", "،"):
        try:
            rows = list(csv.reader(io.StringIO(source, newline=""), delimiter=delimiter, strict=True))
        except csv.Error:
            continue
        if 3 <= len(rows) <= 49 and 2 <= len(rows[0]) <= 4 and all(len(row) == len(rows[0]) for row in rows):
            break
    else:
        reject("Use a header and 2–48 rows with the same 2–4 columns, separated by tabs or commas.",
               "أدخل عناوين الأعمدة ثم صفّين إلى ٤٨ صفًا، وفي كل صف عمودان إلى أربعة. افصل الأعمدة بفاصلة أو بعلامة الجدولة.")
    names = [v.strip() for v in rows[0]]
    if not all(_label(v, 48) for v in names) or len(set(names)) != len(names):
        reject("Give each column a distinct, short name.", "اكتب اسمًا قصيرًا ومختلفًا لكل عمود.")
    series = [{"name": name, "values": []} for name in names[1:]]
    labels = []
    for index, row in enumerate(rows[1:], start=2):
        if not _label(row[0], 72):
            reject(f"Check the category label in row {index}.", f"تحقق من اسم الفئة في الصف {index}.")
        labels.append(row[0].strip())
        for column, raw in zip(series, row[1:]):
            try:
                column["values"].append(_number(raw))
            except ValueError:
                reject(f"Check the number in row {index}, column {column['name']}.",
                       f"تحقق من الرقم في الصف {index}، عمود {column['name']}.")
    if any(all(v is None for v in col["values"]) for col in series):
        reject("Each series needs at least one number.", "أدخل رقمًا واحدًا على الأقل لكل سلسلة.")
    return {"kind": kind, "title": title.strip(), "category": names[0], "labels": labels, "series": series}


@tools.tool("data_chart", "Show an interactive bar or line chart in this conversation. Use supplied or verified "
            "numbers only. Supply a CSV or tab-separated table with a header, category labels, and up to three "
            "numeric series. Leave missing cells empty. Include units in column names.",
            {"kind": {"type": "string", "enum": ["bar", "line"]}, "title": tools._s("Chart title"),
             "table": tools._s("Table with header and 2–48 data rows")}, ["kind", "title", "table"], "read")
def data_chart(ctx, kind, title, table):
    chart = build(kind, title, table)
    return chart["title"], {"chart": chart}
