// 위젯 페이지(../widget)를 앱 안(web/)으로 복사한다. 위젯을 고치면 이 스크립트가 앱에도 그대로 반영한다.
const fs = require("fs"), path = require("path");
const src = path.join(__dirname, "..", "widget"), dst = path.join(__dirname, "web");
fs.rmSync(dst, { recursive: true, force: true });
fs.cpSync(src, dst, { recursive: true });
console.log("web <- widget");
