#!/usr/bin/env bash
# 안드로이드 APK 서명 키를 한 번 만들고 GitHub Secrets 4개에 넣는다. 저장소 쓰기 권한이 있는 사람이 자기 맥에서 한 번만 실행한다.
#   scripts/set-android-signing-secrets.sh [백업 폴더]     (기본: ~/Documents/보안·인증/android-signing)
# - 비밀번호는 무작위로 만들고 화면에 찍지 않는다. 키 · 비밀번호는 백업 폴더(권한 600)에만 남는다.
# - 이 키를 잃어버리면 이미 설치한 사용자 앱을 업데이트할 수 없다(다시 설치해야 한다). 백업 폴더를 꼭 보관한다.
# - 이미 키가 있으면 새로 만들지 않고 그 키로 Secrets 만 다시 넣는다.
set -euo pipefail
REPO="${REPO:-pdynooo/drinkupforest}"
DIR="${1:-$HOME/Documents/보안·인증/android-signing}"
KS="$DIR/drinkupforest-release.keystore"; PW="$DIR/keystore-password.txt"; ALIAS=dufa
command -v keytool >/dev/null || { echo "keytool 이 없어요. JDK 17 을 설치해 주세요"; exit 1; }
command -v gh >/dev/null && gh auth status >/dev/null 2>&1 || { echo "gh 로그인이 필요해요: gh auth login"; exit 1; }
mkdir -p "$DIR"; chmod 700 "$DIR"
if [ ! -f "$KS" ]; then
  umask 077
  openssl rand -base64 33 | tr -d '\n/+=' | cut -c1-32 > "$PW"
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 10000 \
    -dname "CN=Drink Up Forest, O=pdynooo" -storepass:file "$PW" -keypass:file "$PW" >/dev/null 2>&1
  echo "새 서명 키를 만들었어요: $KS"
else
  echo "있는 서명 키를 써요: $KS"
fi
base64 < "$KS" | tr -d '\n' | gh secret set ANDROID_KEYSTORE_B64 -R "$REPO"
gh secret set ANDROID_KEYSTORE_PASSWORD -R "$REPO" < "$PW"
gh secret set ANDROID_KEY_PASSWORD -R "$REPO" < "$PW"
printf '%s' "$ALIAS" | gh secret set ANDROID_KEY_ALIAS -R "$REPO"
echo "Secrets 4개를 넣었어요($REPO). 백업 폴더를 안전한 곳에 보관해 주세요: $DIR"
