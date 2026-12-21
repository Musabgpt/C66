/* Inline data figures. Canvas-free SVG stays crisp when the conversation is resized. */
(function () {
  "use strict";
  var copy = {
    ar: {table: "جدول القيم", missing: "لا توجد قيمة", bar: "أعمدة", line: "خطي", kind: "نوع الرسم",
      title: "عنوان الرسم", data: "الجدول", hint: "الصق جدولًا بعناوين أعمدة. افصل الخلايا بفاصلة أو بعلامة الجدولة.",
      draw: "ارسم في المحادثة", row: "اختر فئة لقراءة قيمها"},
    en: {table: "Data table", missing: "No value", bar: "Bar", line: "Line", kind: "Chart type",
      title: "Chart title", data: "Table", hint: "Paste a table with column headings. Separate cells with commas or tabs.",
      draw: "Chart in conversation", row: "Choose a category to read its values"}
  };
  function node(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined) n.textContent = text;
    return n;
  }
  function svg(tag, attributes) {
    var n = document.createElementNS("http://www.w3.org/2000/svg", tag);
    Object.keys(attributes).forEach(function (key) { n.setAttribute(key, String(attributes[key])); });
    return n;
  }
  function exact(value, words) {
    var n = node("bdi", "", value === null ? words.missing : value);
    n.dir = value === null ? "auto" : "ltr";
    return n;
  }
  function valid(c) {
    return c && ["bar", "line"].includes(c.kind) && typeof c.title === "string" && typeof c.category === "string"
      && Array.isArray(c.labels) && c.labels.length >= 2 && c.labels.length <= 48 && c.labels.every(x => typeof x === "string")
      && Array.isArray(c.series) && c.series.length > 0 && c.series.length <= 3 && c.series.every(s =>
        s && typeof s.name === "string" && Array.isArray(s.values) && s.values.length === c.labels.length
        && s.values.some(v => v !== null) && s.values.every(v => v === null || (typeof v === "string"
          && /^-?\d+(?:\.\d+)?$/.test(v) && Number.isFinite(Number(v)))));
  }
  function table(c, words) {
    var details = node("details", "chart-table"), grid = node("table");
    details.appendChild(node("summary", "", words.table));
    var headers = grid.createTHead().insertRow();
    [c.category].concat(c.series.map(s => s.name)).forEach(function (label) {
      var th = node("th", "", label); th.scope = "col"; th.dir = "auto"; headers.appendChild(th);
    });
    var body = grid.createTBody();
    c.labels.forEach(function (label, i) {
      var tr = body.insertRow(), th = node("th", "", label);
      th.scope = "row"; th.dir = "auto"; tr.appendChild(th);
      c.series.forEach(s => tr.insertCell().appendChild(exact(s.values[i], words)));
    });
    details.appendChild(grid);
    return details;
  }
  function plot(c, lang, select) {
    var values = c.series.flatMap(s => s.values.filter(v => v !== null).map(Number));
    var low = Math.min.apply(null, values), high = Math.max.apply(null, values);
    if (c.kind === "bar") { low = Math.min(low, 0); high = Math.max(high, 0); }
    if (low === high) {
      var pad = Math.abs(low) * 0.05 || 1;
      if (c.kind === "line") low -= pad;
      high += pad;
    }
    var fmt = new Intl.NumberFormat(lang, {maximumSignificantDigits: 4});
    if (fmt.format(low) === fmt.format(high)) fmt = new Intl.NumberFormat(lang, {maximumSignificantDigits: 15});
    var width = 360, right = 348, top = 13, bottom = 150;
    var left = Math.max(44, Math.min(128, Math.max(fmt.format(low).length, fmt.format(high).length) * 6 + 10));
    var slot = (right - left) / c.labels.length;
    var x = i => left + slot * (i + 0.5);
    var y = v => bottom - ((v - low) / (high - low)) * (bottom - top);
    var image = svg("svg", {viewBox: "0 0 360 163", "aria-hidden": "true", class: "chart-plot"});
    var ticks = [low, (high + low) / 2, high];
    if (low < 0 && high > 0 && Math.abs(ticks[1]) > (high - low) * 0.09) ticks[1] = 0;
    ticks.forEach(function (v) {
      image.appendChild(svg("line", {x1: left, x2: right, y1: y(v), y2: y(v), class: v === 0 ? "chart-zero" : "chart-grid"}));
      var tick = svg("text", {x: left - 6, y: y(v) + 4, "text-anchor": "end"});
      tick.textContent = fmt.format(v);
      image.appendChild(tick);
    });
    var marker = svg("line", {x1: x(0), x2: x(0), y1: top, y2: bottom, class: "chart-cursor"});
    image.appendChild(marker);
    c.series.forEach(function (series, j) {
      var group = svg("g", {class: "series-" + j});
      image.appendChild(group);
      var path = [], move = true, bar = slot * .78 / c.series.length;
      series.values.forEach(function (raw, i) {
        if (raw === null) { move = true; return; }
        var v = Number(raw), px = x(i), py = y(v);
        if (c.kind === "line") {
          path.push((move ? "M" : "L") + px + " " + py);
          group.appendChild(svg("circle", {cx: px, cy: py, r: c.labels.length < 16 ? 3 : 1.8}));
          move = false;
        } else {
          group.appendChild(svg("rect", {x: px - slot * .39 + j * bar, y: Math.min(py, y(0)),
            width: bar * .9, height: Math.abs(py - y(0)), rx: Math.min(bar * .15, 2)}));
        }
      });
      if (path.length) group.insertBefore(svg("path", {d: path.join(" ")}), group.firstChild);
    });
    image.addEventListener("click", function (event) {
      var bounds = image.getBoundingClientRect();
      if (!bounds.width) return;
      var px = (event.clientX - bounds.left) * width / bounds.width;
      select(Math.max(0, Math.min(c.labels.length - 1, Math.floor((px - left) / slot))));
    });
    return {image: image, mark: function (i) { marker.setAttribute("x1", x(i)); marker.setAttribute("x2", x(i)); }};
  }
  function figure(c, lang) {
    if (!valid(c)) return null;
    var w = copy[lang] || copy.en, card = node("figure", "data-figure"), title = node("figcaption", "", c.title);
    title.dir = "auto"; card.appendChild(title);
    var key = node("div", "chart-key");
    c.series.forEach(function (s, j) {
      var label = node("span", "series-" + j, s.name); label.dir = "auto"; key.appendChild(label);
    });
    card.appendChild(key);
    var picker = node("select"), output = node("output", "chart-values");
    picker.setAttribute("aria-label", w.row);
    c.labels.forEach(function (label, index) {
      var option = node("option", "", label); option.value = String(index); picker.appendChild(option);
    });
    var drawing = plot(c, lang, choose);
    function choose(i) {
      picker.value = String(i);
      drawing.mark(i);
      output.replaceChildren();
      c.series.forEach(function (s, j) {
        var part = node("span", "series-" + j);
        part.append(node("bdi", "", s.name), document.createTextNode(" "), exact(s.values[i], w));
        output.appendChild(part);
      });
    }
    card.appendChild(drawing.image);
    var ends = node("div", "chart-ends");
    ends.append(node("bdi", "", c.labels[0]), node("bdi", "", c.labels[c.labels.length - 1]));
    card.appendChild(ends);
    var inspect = node("div", "chart-inspect");
    inspect.append(picker, output); card.appendChild(inspect);
    picker.onchange = function () { choose(Number(picker.value)); };
    choose(0);
    card.appendChild(table(c, w));
    return card;
  }
  function benchmark(score, labels) {
    if (!score || !Number.isInteger(score.total) || score.total <= 0 ||
        ![score.baseline, score.passed].every(v => Number.isInteger(v) && v >= 0 && v <= score.total)) return null;
    var fig = node("figure", "data-figure score-figure");
    fig.appendChild(node("figcaption", "", labels[0]));
    [score.baseline, score.passed].forEach(function (value, i) {
      var line = node("div", "score-label"), meter = node("progress");
      var amount = node("bdi", "", value + "/" + score.total);
      amount.dir = "ltr"; line.append(node("span", "", labels[i + 1]), amount);
      meter.max = score.total; meter.value = value;
      meter.setAttribute("aria-label", labels[i + 1]); meter.className = "score-" + i;
      fig.append(line, meter);
    });
    return fig;
  }
  function composer(body, lang, submit) {
    var w = copy[lang] || copy.en, form = node("form", "chart-form");
    function field(label, control) {
      var box = node("label"); box.append(node("span", "", label), control); form.appendChild(box);
    }
    var kind = node("select"), title = node("input"), data = node("textarea");
    ["bar", "line"].forEach(function (k) { var option = node("option", "", w[k]); option.value = k; kind.appendChild(option); });
    title.required = data.required = true; title.maxLength = 100; data.maxLength = 12000;
    title.dir = "auto"; data.dir = "auto"; data.rows = 5;
    data.placeholder = lang === "ar" ? "الشهر,العدد\nيناير,12\nفبراير,18" : "Month,Count\nJanuary,12\nFebruary,18";
    field(w.kind, kind); field(w.title, title); field(w.data, data);
    form.appendChild(node("small", "", w.hint));
    var button = node("button", "btn go", w.draw); button.type = "submit"; form.appendChild(button);
    form.onsubmit = function (event) {
      event.preventDefault();
      if (!form.reportValidity() || !title.value.trim() || !data.value.trim()) return;
      var heads = lang === "ar" ? {bar: "رسم أعمدة", line: "رسم خطي"} : {bar: "Bar chart", line: "Line chart"};
      submit(heads[kind.value] + ": " + title.value.trim() + "\n" + data.value);
    };
    body.appendChild(form);
  }
  window.MusabCharts = {figure: figure, benchmark: benchmark, composer: composer};
})();
