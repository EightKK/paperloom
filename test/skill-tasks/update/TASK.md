# 課題：既存の帳票の修正

部品票（`partTag`）に、発注番号を印字してください。

- 印字データの項目 `purchaseOrder`（最大8文字）は、第1版の `inputs` に宣言済みです。印字だけがありません。
- QRコードの下の空いている場所に、値だけを6pt以上で印字してください。部品の `id` は `purchaseOrder` にしてください。
- ほかの部分は変えないでください。第1版は業務で使用中です。
- 公開する版（`publishedVersion`）の切り替えは、確認の後に別に行います。

## 進め方

- 手順書「paperloom-form-authoring」（Claude Code は `.claude/skills`、Codex は `.agents/skills`）に従って作業してください。
- コマンドは `npm run paperloom -- <コマンド>` で実行できます。必要なものはインストール済みです。
- この課題の途中では質問できません。判断に迷った点は、最後の報告に書いてください。
