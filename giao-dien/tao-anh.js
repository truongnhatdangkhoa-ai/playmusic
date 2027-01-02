// Vẽ hình nền và vật ở giữa của 10 phong cách ra app/src/main/res/drawable-nodpi. Chạy: node giao-dien/tao-anh.js (cần playwright)
const { chromium } = require('playwright'), fs = require('fs'), path = require('path');
const { B } = require('./nen.js'), H = require('./vat.js');
const out = path.join(__dirname, '../app/src/main/res/drawable-nodpi');
(async () => {
  const b = await chromium.launch(), p = await b.newPage();
  const draw = (svg, w, h, q) => p.evaluate(async ([svg, w, h, q]) => {
    const i = new Image(); i.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg); await i.decode();
    const c = document.createElement('canvas'); c.width = w; c.height = h; c.getContext('2d').drawImage(i, 0, 0, w, h); return c.toDataURL('image/webp', q).split(',')[1];
  }, [svg, w, h, q]);
  const save = (n, d) => { const x = Buffer.from(d, 'base64'); fs.writeFileSync(path.join(out, n), x); console.log(n, Math.round(x.length / 1024) + ' KB') };
  for (const k in B) {
    save(`nen_${k}.webp`, await draw(`<svg xmlns="http://www.w3.org/2000/svg" width="1080" height="2337" viewBox="0 0 390 844">${B[k]()}</svg>`, 1080, 2337, 0.86));
    save(`vat_${k}.webp`, await draw(`<svg xmlns="http://www.w3.org/2000/svg" width="738" height="738" viewBox="-123 -123 246 246">${H[k]()}</svg>`, 738, 738, 0.9));
  }
  await b.close();
})();
