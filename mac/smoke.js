// 점검용: 앱을 띄워 콘솔 오류를 모으고 화면을 찍은 뒤 끝낸다.  npx electron smoke.js OUT.png
const { app } = require("electron");
const out = process.argv[process.argv.length - 1];
require("./main.js");
app.on("browser-window-created", (_e, w) => {
  w.webContents.on("console-message", (_ev, level, msg) => { if (level >= 2) console.log("console:", msg); });
  w.webContents.on("did-finish-load", () => setTimeout(async () => {
    const r = await w.webContents.executeJavaScript(`(async()=>{document.querySelector('#sip').click(); await new Promise(r=>setTimeout(r,400)); return [document.body.className, document.querySelector('#pill').textContent, !!window.claude]})()`);
    console.log("state:", JSON.stringify(r));
    const img = await w.webContents.capturePage(); require("fs").writeFileSync(out, img.toPNG());
    app.isQuitting = true; app.exit(0);
  }, 2500));
});
