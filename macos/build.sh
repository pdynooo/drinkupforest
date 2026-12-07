#!/bin/bash
# Mac 앱 빌드: Apple 실리콘 + Intel 유니버설, macOS 12 이상. 결과는 dist/에 .app · .zip · .dmg
#   ./build.sh            앱을 빌드하고 zip · dmg 까지 만든다
#   ./build.sh package    dist/의 앱으로 zip · dmg 만 다시 만든다 (공증 티켓을 붙인 뒤 릴리스에서 쓴다)
# SIGN_IDENTITY="Developer ID Application: …" 가 있으면 그 인증서로 서명한다(Hardened Runtime · 타임스탬프).
# 없으면 ad-hoc 서명이라 이 맥에서만 바로 열린다. 릴리스 서명은 .github/workflows/release.yml 이 한다.
set -euo pipefail
cd "$(dirname "$0")"
VER=$(cat VERSION)
NAME="Drink Up Forest"
APP="dist/$NAME.app"

package() {
  rm -rf build/dmg dist/*.zip dist/*.dmg
  (cd dist && ditto -c -k --keepParent "$NAME.app" "DrinkUpForest-$VER.zip")
  mkdir -p build/dmg && cp -R "$APP" build/dmg/ && ln -s /Applications build/dmg/Applications
  hdiutil create -volname "$NAME" -srcfolder build/dmg -ov -format UDZO "dist/DrinkUpForest-$VER.dmg" >/dev/null
  du -sh "$APP" dist/*.zip dist/*.dmg
}
if [ "${1:-}" = package ]; then package; exit 0; fi

rm -rf dist build && mkdir -p dist build "$APP/Contents/MacOS" "$APP/Contents/Resources"

for arch in arm64 x86_64; do
  swiftc -O -swift-version 5 -target "$arch-apple-macos12" -o "build/app-$arch" main.swift Updater.swift AuthCheck.swift \
    -framework AppKit -framework WebKit -framework Carbon -framework UserNotifications -framework AuthenticationServices
done
lipo -create build/app-arm64 build/app-x86_64 -output "$APP/Contents/MacOS/DrinkUpForest"

cp bridge.js "$APP/Contents/Resources/"
cp -R ../widget "$APP/Contents/Resources/web"

# 아이콘: icon.png(1024) → AppIcon.icns
ICON=build/AppIcon.iconset; mkdir -p "$ICON"
for s in 16 32 128 256 512; do
  sips -z $s $s icon.png --out "$ICON/icon_${s}x${s}.png" >/dev/null
  sips -z $((s*2)) $((s*2)) icon.png --out "$ICON/icon_${s}x${s}@2x.png" >/dev/null
done
iconutil -c icns "$ICON" -o "$APP/Contents/Resources/AppIcon.icns"

cat > "$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>CFBundleName</key><string>$NAME</string>
  <key>CFBundleDisplayName</key><string>$NAME</string>
  <key>CFBundleIdentifier</key><string>com.pdynooo.drinkupforest</string>
  <key>CFBundleExecutable</key><string>DrinkUpForest</string>
  <key>CFBundleIconFile</key><string>AppIcon</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>$VER</string>
  <key>CFBundleVersion</key><string>$VER</string>
  <key>LSMinimumSystemVersion</key><string>12.0</string>
  <key>LSApplicationCategoryType</key><string>public.app-category.healthcare-fitness</string>
  <key>NSHighResolutionCapable</key><true/>
</dict></plist>
PLIST

if [ -n "${SIGN_IDENTITY:-}" ]; then
  codesign --force --options runtime --timestamp --sign "$SIGN_IDENTITY" "$APP"
else
  codesign --force --deep -s - "$APP"
fi
codesign --verify --strict "$APP"
package
