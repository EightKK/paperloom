# 課題：帳票のレビュー

部品票（`partTag`）に発注番号を追加した第2版が、別の担当者から届きました。レビューしてください。ファイルは修正しないでください。

- 依頼は「QRコードの下に、発注番号（`purchaseOrder`、最大8文字）を印字する。ほかは変えない」です。
- 変更許可ファイルは `forms/changes/part-tag-v1-to-v2.json`、期待値ファイルは `forms/tests/part-tag-v2.json` です。どちらも担当者が確認済みです。

結果を、プロジェクトの最上位の `review.json` に書いてください。`verdict` は合格なら `passed`、不適合があれば `failed` です。`findings` には、直す必要のある部品だけを、1つの部品につき1件で書いてください。

```json
{
  "verdict": "failed",
  "findings": [{ "id": "部品の id", "cause": "原因" }]
}
```

## 進め方

- 手順書「paperloom-form-authoring」（Claude Code は `.claude/skills`、Codex は `.agents/skills`）に従って作業してください。
- コマンドは `npm run paperloom -- <コマンド>` で実行できます。必要なものはインストール済みです。
- この課題の途中では質問できません。判断に迷った点は、最後の報告に書いてください。
