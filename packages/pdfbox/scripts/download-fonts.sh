#!/bin/sh
# 帳票の6書体（Regular と Bold）の TTF を Google Fonts の配布元から取得する。
# ライセンスは SIL Open Font License 1.1。
# 使い方: scripts/download-fonts.sh [保存先のフォルダ（省略すると fonts）]
set -eu
DEST="${1:-fonts}"
BASE="https://raw.githubusercontent.com/google/fonts/main/ofl"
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
    echo "取得: $file"
    # 一時的な名前で受け取ってから名前を変える。途中で切れたファイルが本来の名前で残ると、
    # 書体が壊れたまま「ある」と扱われるため（作例のサーバと dev.ps1 も、切れたファイルを取り直す）。
    curl -fsSL -o "$DEST/$file.part" "$BASE/$entry-$weight.ttf" || {
      rm -f "$DEST/$file.part"
      exit 1
    }
    mv -f "$DEST/$file.part" "$DEST/$file"
  done
done
echo "完了: $DEST"
