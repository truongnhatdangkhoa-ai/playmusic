// Lấy trang đọc truyện từ kho app-doc-truyen, ghép với phần của app Kỳ Kỳ, ghi vào app/src/main/assets/truyen/.
// Chạy: node truyen-web/dong-bo.mjs ../app-doc-truyen
// Trang gốc đổi khác tới mức một chỗ sửa không còn khớp thì dừng và báo đúng chỗ đó.
import fs from 'node:fs';
import path from 'node:path';

const here = path.dirname(new URL(import.meta.url).pathname);
const src = path.resolve(process.argv[2] || '../app-doc-truyen');
const out = path.join(here, '../app/src/main/assets/truyen');
const read = f => fs.readFileSync(path.join(here, f), 'utf8');
let html = fs.readFileSync(path.join(src, 'index.html'), 'utf8');
function sub(from, to) {
  const n = html.split(from).length - 1;
  if (n !== 1) throw new Error(`Cần đúng 1 chỗ, thấy ${n}: ${from.slice(0, 80)}`);
  html = html.replace(from, () => to);
}

sub('<head>', `<head>\n<script>\n${read('cau-noi.js')}</script>`);
sub('</style>\n</head>', `</style>\n<style>\n${read('gop.css')}</style>\n</head>`);
// về tủ truyện vẫn nghe tiếp
sub('function goLib(){stop();', 'function goLib(){');
sub("if(cur===old&&!$('#reader').hidden)goLib();", 'if(cur===old){stop();goLib()}');
// phần của app chạy sau cùng, trong cùng khối mã nên dùng được biến của trang
sub(',200)});loadCustom();\n}\n</script>', `,200)});const kCustom=loadCustom();\n${read('gop.js')}}\n</script>`);
// máy chưa có giọng tiếng Việt: chỉ sang giọng Piper, bỏ phần dành cho iPhone
sub('<li>iPhone: Cài đặt → Trợ năng → Nội dung được đọc → Giọng nói → Tiếng Việt → tải giọng Linh.</li></ol>Cài xong thì tải lại trang này.', '</ol>');
sub('Máy vẫn sẽ thử đọc, nhưng có thể đọc sai dấu. Cách cài giọng miễn phí:<ol><li>Android:', 'Cách nhanh nhất: bấm nút cài đặt ở trên, chọn Giọng Piper rồi tải một giọng (khoảng 61 MB). Hoặc cài giọng của Google:<ol><li>');
// chữ nói về trình duyệt
html = html.replaceAll('Truyện chỉ lưu trên trình duyệt của máy này.', 'Truyện chỉ lưu trên máy này.');

html = html.replace("['auto','Theo máy']", "['auto','Theo app']").replaceAll(' vào trình duyệt…', ' vào máy…');

fs.mkdirSync(out, { recursive: true });
fs.writeFileSync(path.join(out, 'index.html'), html);
// ort/: bộ đọc dự phòng chạy trong trang, dùng khi onnxruntime của Android không chạy được trên máy đó
fs.cpSync(path.join(here, 'bia'), path.join(out, 'bia'), { recursive: true });
for (const d of ['piper', 'pdfjs', 'ort']) fs.cpSync(path.join(src, d), path.join(out, d), { recursive: true });
console.log('Đã ghép vào', path.relative(process.cwd(), out));
