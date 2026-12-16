// docs/report.html 안의 집계 코드를 그대로 실행해서 문항별 집계를 JSON으로 뽑는다.
// 사용: node scripts/survey/export_data.js docs/report.html out.json
const fs = require('fs');
const [, , src, out] = process.argv;
const html = fs.readFileSync(src, 'utf8');
const blocks = [...html.matchAll(/<script(?: id="data" type="application\/json")?>([\s\S]*?)<\/script>/g)];
const dataText = html.match(/<script id="data" type="application\/json">([\s\S]*?)<\/script>/)[1];
const code = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1]).join('\n');
const mk = () => new Proxy(function () {}, {
  get: (t, k) => k === 'textContent' ? dataText : k === Symbol.toPrimitive ? () => '' : mk(),
  set: () => true, apply: () => mk(),
});
const html_by_id = {};
const mkEl = id => ({ textContent: dataText, set innerHTML(v) { html_by_id[id] = v; }, get innerHTML() { return html_by_id[id] || ''; }, insertAdjacentHTML() {}, addEventListener() {}, scrollIntoView() {} });
const els = {};
global.window = global;
global.document = { getElementById: id => els[id] || (els[id] = mkEl(id)), querySelector: () => mkEl('q'), querySelectorAll: () => [] };
new Function(code)();
fs.writeFileSync(out, JSON.stringify({ n: JSON.parse(dataText).length - 1, items: global.__EXPORT, html: html_by_id }, null, 1), 'utf8');
console.log('문항', global.__EXPORT.length, '개를', out, '에 썼어요.');
