import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';

const source = name => readFileSync(new URL('../assistant_ui/' + name, import.meta.url), 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));
const chart = {kind: 'line', title: 'Quarter <Q>', category: 'Month', labels: ['March', 'April', 'May'],
  series: [{name: 'Net', values: ['-3.80', null, '8']}, {name: 'Returns', values: ['0', '1', '3']}]};

function page(t) {
  const dom = new JSDOM(source('index.html'), {runScripts: 'outside-only', pretendToBeVisual: true, url: 'http://localhost/'});
  t.after(() => dom.window.close());
  const w = dom.window;
  w.eval(source('assistant_charts.js'));
  return w;
}

test('Live is phone-only and begins only after an explicit start, including the accessibility fallback', async t => {
  for (const mode of ['absent', 'disabled', 'active']) {
    const w = page(t), d = w.document, calls = [];
    if (mode !== 'absent') w.NewAlPhone = {
      startScreenGuide: arabic => { calls.push(arabic); return mode === 'active'; },
      openAccessibilitySettings: () => calls.push('settings')
    };
    w.EventSource = class {};
    w.fetch = async path => ({ok: true, json: async () => path === '/api/state' ? {settings: {lang: 'ar'}} : {}});
    w.eval(source('assistant.js'));
    await tick(); await tick();
    assert.equal(d.querySelector('#live-start').hidden, mode === 'absent');
    if (mode === 'absent') continue;
    d.querySelector('#live-start').click();
    assert.match(d.querySelector('.live-note').textContent, /أسماء الأزرار/);
    assert.deepEqual(calls, []);
    d.querySelector('.live-intro button').click();
    assert.deepEqual(calls, [true]);
    assert.equal(d.querySelector('#sheet').hidden, mode === 'active');
    if (mode === 'disabled') {
      assert.ok(d.querySelector('.live-intro [role=alert]'));
      d.querySelector('.live-intro button').click();
      assert.deepEqual(calls, [true, 'settings']);
    }
  }
});

test('hands-free voice needs an explicit tap, retains manual mode and handles unavailable access', async t => {
  for (const enabled of [false, true]) {
    const w = page(t), d = w.document, calls = [];
    w.NewAlPhone = {startScreenGuide: () => { calls.push('manual'); return true; },
      startLiveVoice: ar => { calls.push(ar); return enabled; }, status: () => JSON.stringify({accessibility: enabled}),
      openAccessibilitySettings: () => calls.push('settings')};
    w.EventSource = class {};
    w.fetch = async path => ({ok: true, json: async () => path === '/api/state' ? {settings: {lang: 'ar'}} : {}});
    w.eval(source('assistant.js'));
    await tick(); await tick();
    d.querySelector('#live-start').click();
    assert.deepEqual(calls, []);
    assert.match(d.querySelector('.live-intro').textContent, /أوقف الاستماع/);
    d.querySelector('.live-voice').click();
    assert.deepEqual(calls, [true]);
    assert.equal(d.querySelector('#sheet').hidden, enabled);
    if (!enabled) assert.ok(d.querySelector('.live-intro [role=alert]'));
  }
});

test('development shows actual phone timing separately and works on older phones', async t => {
  for (const supported of [true, false]) {
    const w = page(t), d = w.document;
    w.NewAlPhone = supported ? {liveLearning: () => JSON.stringify({verified: 27, trials: 3, changes: 2,
      resets: 1, firstMs: 105, testedAt: 0})} : {};
    w.EventSource = class {};
    w.fetch = async path => ({ok: true, json: async () => path === '/api/state' ? {settings: {lang: 'en'}} :
      path === '/api/assistant/development' ? {history: [], instructions: [], build: 151} : {}});
    w.eval(source('assistant.js'));
    await tick();
    d.querySelector('.task-library').click();
    Array.from(d.querySelectorAll('#sheet-body button')).find(b => b.textContent === 'Skill development').click();
    await tick();
    const report = d.querySelector('#sheet-body').textContent;
    assert.match(report, /App build151/);
    assert.equal(report.includes('Verified launches27'), supported);
    if (supported) assert.match(report, /Timing evaluations3Applied adjustments2Rollbacks1/);
  }
});

test('line gaps, exact values, category selection and quoted titles', t => {
  const w = page(t);
  const fig = w.MusabCharts.figure(chart, 'ar');
  assert.equal(fig.querySelector('figcaption').textContent, 'Quarter <Q>');
  assert.equal(fig.querySelector('figcaption').childElementCount, 0);
  const path = fig.querySelector('.series-0 path').getAttribute('d');
  assert.equal(path.match(/M/g).length, 2);
  assert.ok(!path.includes('L'));
  assert.equal(fig.querySelector('tbody tr td').textContent, '-3.80');
  const select = fig.querySelector('select');
  select.value = '1';
  select.dispatchEvent(new w.Event('change'));
  assert.ok(fig.querySelector('output').textContent.includes('لا توجد قيمة'));
  assert.equal(fig.querySelectorAll('tbody tr').length, 3);
  assert.equal(w.MusabCharts.figure({...chart, series: [{name: 'Bad', values: ['1', 'Infinity', '2']}]}, 'en'), null);
});

test('negative bars and zero use a single shared zero baseline', t => {
  const w = page(t);
  const fig = w.MusabCharts.figure({...chart, kind: 'bar'}, 'en');
  const [negative, positive] = fig.querySelectorAll('g.series-0 rect');
  const baseline = Number(negative.getAttribute('y'));
  assert.ok(baseline > Number(positive.getAttribute('y')));
  assert.ok(Math.abs(Number(positive.getAttribute('y')) + Number(positive.getAttribute('height')) - baseline) < 1e-8);
  assert.equal(fig.querySelector('g.series-1 rect').getAttribute('height'), '0');
});

test('history restores a chart only for a successful data_chart receipt; composer sends a normal chat turn', async t => {
  const w = page(t), d = w.document, sent = [];
  w.localStorage.setItem('ma.session', 's');
  w.EventSource = class {};
  w.fetch = async (path, opt) => {
    let reply = {};
    if (path === '/api/state') reply = {settings: {lang: 'en'}};
    if (path === '/api/sessions/s') reply = {events: [
      {type: 'turn_start', text: 'Chart'},
      ...[{name: 'browser', ok: true}, {name: 'data_chart', ok: false}, {name: 'data_chart', ok: true, denied: true},
        {name: 'data_chart', ok: true}].map(flags => ({type: 'tool_end', meta: {chart}, ...flags})),
      {type: 'turn_end', seconds: .23}]};
    if (path === '/api/sessions' && opt.method === 'POST') reply = {id: 'new'};
    if (path.endsWith('/send')) sent.push(JSON.parse(opt.body));
    return {ok: true, json: async () => reply};
  };
  w.eval(source('assistant.js'));
  await tick(); await tick();
  assert.equal(d.querySelectorAll('#messages .data-figure').length, 1);
  assert.match(d.querySelector('.steps').textContent, /230/);
  d.querySelector('#new-chat').click();
  d.querySelector('.task-chart').click();
  const form = d.querySelector('.chart-form');
  form.querySelector('input').value = 'Balance';
  form.querySelector('select').value = 'line';
  form.querySelector('textarea').value = 'Item\tCost\tCount\nA\t-1\t2\nB\t4\t';
  form.querySelector('button').click();
  await tick();
  assert.equal(sent.length, 1);
  assert.equal(sent[0].text, 'Line chart: Balance\nItem\tCost\tCount\nA\t-1\t2\nB\t4\t');
  assert.equal(d.querySelector('#send').getAttribute('aria-label'), 'Stop');
});

test('browsing skills keeps the owner, isolates guide output, preserves drafts and skips warm-up', async t => {
  const w = page(t), d = w.document, requests = [];
  let events;
  w.EventSource = class { constructor() { events = this; } };
  w.fetch = async (path, opt) => {
    const body = opt.body && JSON.parse(opt.body);
    requests.push({path, body});
    let reply = {};
    if (path === '/api/state') reply = {settings: {lang: 'en'}};
    if (path === '/api/assistant/skills') reply = {enabled: true, skills: [], installed: []};
    if (path === '/api/assistant/catalog') {
      reply = body.query ? {catalog_ids: ['author/flashcards'], writing: ['author/flashcards']}
        : {catalog_ids: ['author/other'], next_page: 'abc'};
    }
    if (path === '/api/sessions') reply = {id: 'guide-test'};
    return {ok: true, json: async () => reply};
  };
  w.eval(source('assistant.js'));
  await tick();
  d.querySelector('#thread').scrollTop = 75;
  d.querySelector('#new-chat').click();
  assert.equal(d.querySelector('#thread').scrollTop, 0);
  d.querySelector('#input').value = 'unsent draft';
  d.querySelector('.task-library').click();
  await tick();
  Array.from(d.querySelectorAll('#sheet-body button')).find(b => b.textContent === 'Search ClawHub').click();
  await tick();
  assert.equal(d.querySelector('.catalog-actions .btn'), null);
  d.querySelector('.catalog-search input').value = 'flashcards';
  d.querySelector('.catalog-search button').click();
  await tick();
  d.querySelector('.catalog-actions .btn').click();
  d.querySelector('.chart-form textarea').value = 'Test passage';
  d.querySelector('.chart-form button').click();
  await tick();
  assert.equal(requests.find(c => c.path === '/api/sessions').body.warm, false);
  assert.equal(requests.find(c => c.path.endsWith('/send')).body.text, 'ClawHub guide: author/flashcards\nTest passage');
  assert.equal(d.querySelector('#input').value, 'unsent draft');
  events.onmessage({data: JSON.stringify({session: 'guide-test', type: 'tool_end', name: 'clawhub_text',
    ok: true, meta: {draft: '<a href="https://example.org/">untrusted</a>'}})});
  assert.equal(d.querySelector('.guide-draft').childElementCount, 0);
  assert.match(d.querySelector('.guide-draft').textContent, /untrusted/);
});

test('a voice request reads the finished guide once rather than just the attribution', async t => {
  const w = page(t), spoken = [];
  let events;
  w.NewAlPhone = {browserVoiceAnswer: (id, words) => spoken.push([id, words])};
  w.EventSource = class { constructor() { events = this; } };
  w.fetch = async path => ({ok: true, json: async () =>
    path === '/api/state' ? {settings: {lang: 'en'}} : path === '/api/sessions' ? {id: 'voice-test'} : {}});
  w.eval(source('assistant.js'));
  await tick();
  const emit = e => events.onmessage({data: JSON.stringify({session: 'voice-test', ...e})});
  w.browserVoiceQuestion('first', 'Make a study card', {url: 'https://example.org/'});
  await tick();
  emit({type: 'turn_start', text: 'Make a study card'});
  emit({type: 'tool_end', name: 'clawhub_text', ok: true, meta: {draft: 'Capital of Italy? Rome.'}});
  emit({type: 'assistant', text: 'Used guide author/flashcards', final: true, literal: true, guide: true});
  emit({type: 'turn_end', answer: 'Used guide author/flashcards', seconds: 1});
  assert.deepEqual(spoken, [['first', 'Capital of Italy? Rome.']]);
  w.browserVoiceQuestion('second', 'What next?', {});
  await tick();
  emit({type: 'turn_start', text: 'What next?'});
  emit({type: 'assistant', text: 'Try again tomorrow.', final: true});
  emit({type: 'turn_end', answer: 'Try again tomorrow.', seconds: 1});
  assert.deepEqual(spoken[1], ['second', 'Try again tomorrow.']);
});
