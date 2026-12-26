#!/bin/sh
# 帳票の6書体（Regular と Bold）の TTF を Google Fonts の配布元から取得する。
# ライセンスは SIL Open Font License 1.1。
# 使い方: scripts/download-fonts.sh [保存先のフォルダ（省略すると fonts）]
#
# 書体が更新されると字の形や幅が変わり、帳票を直していないのに描画の結果が変わる。いつ取得しても同じ結果になるよう、
# 配布元の版（コミット）を固定し、ファイルのハッシュ（fonts.sha256）で同じものかを確かめる。
# 書体を新しくするときは、COMMIT（scripts/dev.ps1 の $FontCommit も）と fonts.sha256 を直し、
# npm run font-coverage と npm run compare-renderers で確かめる。
set -eu
DEST="${1:-fonts}"
COMMIT="d50d12f162efc7bde4ce60f64b03949c56c9f317"
BASE="https://raw.githubusercontent.com/google/fonts/$COMMIT/ofl"
HASHES="$(dirname "$0")/fonts.sha256"

# ファイルのハッシュを出す。macOS には sha256sum がないことがあるので、shasum も使う。
hash_of() {
  if command -v sha256sum > /dev/null 2>&1; then
    sha256sum < "$1"
  else
    shasum -a 256 < "$1"
  fi | cut -d ' ' -f 1
}

mkdir -p "$DEST"
# 書体のファイル名は Java の FontLibrary と同じ（test/consistency/font-files.test.ts で一致を確かめる）。
for entry in \
  bizudgothic/BIZUDGothic \
  bizudmincho/BIZUDMincho \
  bizudpgothic/BIZUDPGothic \
  bizudpmincho/BIZUDPMincho \
  zenoldmincho/ZenOldMincho \
  zenmarugothic/ZenMaruGothic
do
  for weight in Regular Bold; do
    file="$(basename "$entry")-$weight.ttf"
    expected="$(awk -v file="$file" '$2 == file { print $1 }' "$HASHES")"
    if [ -f "$DEST/$file" ] && [ "$(hash_of "$DEST/$file")" = "$expected" ]; then
      echo "取得済み: $file"
      continue
    fi
    echo "取得: $file"
    # 一時的な名前で受け取ってから名前を変える。途中で切れたファイルが本来の名前で残ると、
    # 書体が壊れたまま「ある」と扱われるため（作例のサーバと dev.ps1 も、切れたファイルを取り直す）。
    # 配布元は一時的に 503 などを返すことがあるので、間を空けて5回まで取り直す（404 などは取り直さない）。
    curl -fsSL --retry 5 --retry-connrefused -o "$DEST/$file.part" "$BASE/$entry-$weight.ttf" || {
      rm -f "$DEST/$file.part"
      exit 1
    }
    actual="$(hash_of "$DEST/$file.part")"
    if [ "$actual" != "$expected" ]; then
      rm -f "$DEST/$file.part"
      echo "取得した書体が、決めた版と違います: $file（期待 $expected・実際 $actual）" >&2
      exit 1
    fi
    mv -f "$DEST/$file.part" "$DEST/$file"
  done
done
echo "完了: $DEST"
