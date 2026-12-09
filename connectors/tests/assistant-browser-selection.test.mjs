import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';

const source = file => readFileSync(new URL('../assistant_ui/' + file, import.meta.url), 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));

async function conversation(t) {
  const dom = new JSDOM(source('index.html'), {runScripts: 'outside-only', pretendToBeVisual: true, url: 'http://localhost/'});
  t.after(() => dom.window.close());
  const w = dom.window, d = w.document, calls = [], draws = [], rings = [];
  let events, releaseUpload;
  w.localStorage.setItem('ma.session', 'test');
  w.EventSource = class { constructor() { events = this; } };
  w.fetch = async (path, opt) => {
    calls.push({path, body: opt.body && JSON.parse(opt.body)});
    let data = {};
    if (path === '/api/state') data = {settings: {lang: 'en'}};
    if (path === '/api/assistant/upload') {
      await new Promise(resolve => { releaseUpload = resolve; });
      data = {file: {path: '/shared/page-selection-123.jpg'}};
    }
    return {ok: true, json: async () => data};
  };
  w.Image = function () {
    const img = d.createElement('img');
    Object.defineProperties(img, {
      naturalWidth: {value: 400}, naturalHeight: {value: 800}, width: {value: 400}, complete: {value: true},
      src: {set() { setImmediate(() => img.onload()); }}
    });
    return img;
  };
  w.HTMLCanvasElement.prototype.getContext = () => ({
    drawImage: (...args) => draws.push(args),
    getImageData: () => ({data: new Uint8ClampedArray([42, 156, 111, 255])}),
    beginPath() {}, arc: (...args) => rings.push(args), stroke() {}
  });
  w.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/jpeg;base64,Y3JvcA==';
  w.eval(source('assistant.js'));
  await tick();
  const emit = data => events.onmessage({data: JSON.stringify({session: 'test', ...data})});
  emit({type:'turn_start', text:'Open the website'});
  emit({type:'tool_start', name:'browser', id:'1', args:{op:'open', url:'https://example.org/'}});
  await tick();
  emit({type:'turn_end', answer:'Done', seconds:1});
  const button = d.querySelector('.browser-screen');
  button.getBoundingClientRect = () => ({left:30, top:100, bottom:250, width:200, height:150});
  button.querySelector('img').getBoundingClientRect = () => ({left:30, top:100, width:200, height:400});
  const select = () => button.dispatchEvent(new w.MouseEvent('click', {detail:1, clientX:130, clientY:245}));
  return {d, calls, draws, rings, select, finishUpload: () => releaseUpload()};
}

test('pointing near the clipped bottom attaches the visible pixels with the indicated point marked', async t => {
  const {d, calls, draws, rings, select, finishUpload} = await conversation(t);
  select();
  const [, left, top, width, height] = draws[0];
  assert.equal(width, 300);
  assert.equal(top + height, 300);
  assert.deepEqual(rings[0].slice(0, 2), [200 - left, 290 - top]);
  assert.equal(d.querySelectorAll('#attached .part-thumb').length, 1);
  assert.ok(!calls.some(c => c.path.endsWith('/upload')));
  d.querySelector('#input').value = 'What is marked?';
  d.querySelector('#send').click();
  d.querySelector('#send').click();
  assert.equal(calls.filter(c => c.path.endsWith('/upload')).length, 1);
  finishUpload();
  await tick();
  const sends = calls.filter(c => c.path.endsWith('/send'));
  assert.equal(sends.length, 1);
  assert.match(sends[0].body.text, /What is marked\?[\s\S]*\/shared\/page-selection-123\.jpg$/);
  assert.match(sends[0].body.text, /Pixel color at the selected point \(sRGB\) #2a9c6f/);
});

test('reselection replaces the crop and switching chats during upload discards the pending send', async t => {
  const {d, calls, select, finishUpload} = await conversation(t);
  select();
  select();
  assert.equal(d.querySelectorAll('#attached .part-thumb').length, 1);
  d.querySelector('#send').click();
  d.querySelector('#new-chat').click();
  finishUpload();
  await tick();
  assert.equal(d.querySelector('#attached').hidden, true);
  assert.ok(!calls.some(c => c.path.endsWith('/send')));
});
