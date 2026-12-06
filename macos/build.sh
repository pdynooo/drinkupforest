#!/bin/bash
# Mac 앱 빌드: Apple 실리콘 + Intel 유니버설, macOS 12 이상. 결과는 dist/에 .app · .zip · .dmg
set -euo pipefail
cd "$(dirname "$0")"
VER=$(cat VERSION)
NAME="Drink Up Forest"
APP="dist/$NAME.app"
rm -rf dist build && mkdir -p dist build "$APP/Contents/MacOS" "$APP/Contents/Resources"

for arch in arm64 x86_64; do
  swiftc -O -swift-version 5 -target "$arch-apple-macos12" -o "build/app-$arch" main.swift \
    -framework AppKit -framework WebKit -framework Carbon -framework UserNotifications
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

codesign --force --deep -s - "$APP"
(cd dist && ditto -c -k --keepParent "$NAME.app" "DrinkUpForest-$VER.zip")
mkdir -p build/dmg && cp -R "$APP" build/dmg/ && ln -s /Applications build/dmg/Applications
hdiutil create -volname "$NAME" -srcfolder build/dmg -ov -format UDZO "dist/DrinkUpForest-$VER.dmg" >/dev/null
du -sh "$APP" dist/*.zip dist/*.dmg
