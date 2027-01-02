// Build an offline document from the same text and numbers as the table.
// Do not serialize the page, hidden metadata or associated account records.
export function tableDocument(caption, headers, rows) {
  const text = value => String(value == null || value === '' ? 'Unavailable' : value)
    .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');
  const head = headers.map(label => `<th scope="col">${text(label)}</th>`).join('');
  const body = rows.map(([label, ...cells]) =>
    `<tr><th scope="row">${text(label)}</th>${cells.map(v => `<td>${text(v)}</td>`).join('')}</tr>`
  ).join('\n');
  return `<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${text(caption)}</title><style>
body{margin:1rem auto;padding:0 1rem;max-width:70rem;font:1rem/1.6 system-ui;overflow-wrap:anywhere}
div{overflow:auto}div:focus{outline:3px solid currentColor;outline-offset:3px}
table{border-collapse:collapse;text-align:left;overflow-wrap:normal}
th,td{border:1px solid currentColor;padding:.5rem}caption{text-align:left;font-weight:bold}
</style></head><body><main><h1>${text(caption)}</h1>
<p id="help">${rows.length} records. Focus the table and use the arrow keys to scroll across columns.</p>
<div tabindex="0" role="region" aria-labelledby="caption" aria-describedby="help">
<table><caption id="caption">${text(caption)}</caption>
<thead><tr>${head}</tr></thead><tbody>${body}</tbody></table></div>
</main></body></html>`;
}

export function downloadTable(filename, caption, headers, rows) {
  const html = tableDocument(caption, headers, rows);
  const url = URL.createObjectURL(new Blob([html], { type: 'text/html;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 30000);
}
