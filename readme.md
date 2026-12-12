# ETTCounter

[English (readme-en.md)](readme-en.md)

**ETTCounter** は、Meta Quest の VR 卓球ゲーム **Eleven Table Tennis（ETT）** のプレイ記録をわかりやすく見返せる、無料・非公式のコンパニオンアプリです。

**Meta Quest 本体**、**Android**（スマホ・タブレット・折りたたみ端末）、**iPhone / iPad** に対応しています。アカウント登録やクラウド送信は一切なく、データはすべて自分の端末内だけに保存されます。

<p>
  <a href="https://apps.apple.com/app/ettcounter/id6841725526">
    <img src="https://tools.applemediaservices.com/api/badges/download-on-the-app-store/black/ja-jp?size=250x83" alt="App Storeからダウンロード" height="44">
  </a>
</p>
<sub>Meta Quest / Android 版は <a href="https://github.com/jinyongnan810/ETTCounter/releases">GitHub Releases</a> からダウンロードできます。</sub>

---

## 画面イメージ

<table>
  <tr>
    <td align="center" width="55%">
      <img src="metaquest/screenshots/jp/01_today_dashboard.png" alt="Meta Quest 版の今日のダッシュボード" /><br />
      <sub>Meta Quest 版：今日のダッシュボード</sub>
    </td>
    <td align="center" width="45%">
      <img src="ios/screenshots/iPhone18Pro/jp/01_today_dashboard.png" alt="iPhone 版の今日のダッシュボード" width="240" /><br />
      <sub>iPhone 版：今日のダッシュボード</sub>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2">
      <img src="metaquest/screenshots/jp/03_history_day_heatmap_top.png" alt="履歴・ヒートマップと試合勝率" width="640" /><br />
      <sub>履歴＆統計：アクティビティカレンダーと試合勝率サマリー</sub>
    </td>
  </tr>
</table>

---

## できること

- **今日の打球をひと目でチェック（今日タブ）**
  - **サーブ数**・**ラリー打球数**・**試合数（勝敗）**を自動集計します。
  - **フォア側 / ミドル / バック側**の打球割合と、**トップスピン / カット・ツッツキ / フラット**の回転割合を表示します。
  - ボールの**平均・最高速度（m/s）**や、**上・下・横の最大回転数（回転/秒）**も確認できます。
  - 利き手はプレイログから自動で判定されます（台のセンターライン付近 ±10 cm の打球は「ミドル」として集計されます）。
- **練習の継続と成長を振り返る（履歴＆統計タブ）**
  - **アクティビティカレンダー（ヒートマップ）**で、プレイした日と打球量の濃淡をひと目で確認できます。
  - **日別・週別・月別・年別**を切り替えて、過去との比較ができます。
- **試合ごとの詳しい振り返り（試合詳細）**
  - ランク戦・カジュアル戦のセットスコアや相手の ELO レートを記録します。
  - 画面上部の **「自分 / 相手」切り替え** で、相手視点の打球データや勝率も見られます。
  - **サーブ得点率・レシーブ得点率**、不返球・サーブミス数、打球エリア別・回転別・打法別・サーブ種別・ラリー長さ別（1〜3打 / 1〜5打 / 6〜9打 / 10球以上）の勝率を確認できます。
- **フリー練習の分析（フリー練習詳細）**
  - 練習中のショット割合やサーブ種別、トスから始まったラリーの長さ分布（1〜3打 / 4〜5打 / 6〜9打 / 10打以上）を確認できます。

---

## どちらのデバイスで使うのがおすすめ？

| 使うデバイス                | 特徴                                                                                                                 |
| --------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| **Meta Quest 単体**         | ヘッドセット内でそのまま完結します。IP アドレスの入力は不要です。                                                    |
| **Android / iPhone / iPad** | Quest と**同じ Wi-Fi** につないでおけば、VR ゴーグルを外したあとにスマホやタブレットの大画面でゆっくり確認できます。 |

---

## かんたんセットアップ（3 ステップ）

### ステップ 1：Eleven Table Tennis 側の設定を 2 つオンにする

Meta Quest で **Eleven Table Tennis** を開き、ゲーム内の設定から次の 2 つを有効にしてください。（最初の一度だけで OK です）

1. **ログ記録を有効にする**
   **設定 → 上級 → Logging → `Logging Enabled` にチェック**
   （英語表示の場合：`Settings → Advanced → Logging → Logging Enabled`）
2. **ファイル共有を有効にする**
   **設定 → 上級 → Network → File Sharing → `Start Sharing` を選択**
   （英語表示の場合：`Settings → Advanced → Network → File Sharing → Start Sharing`）

> 💡 **スマホ・タブレットで使う場合：** Quest と**同じ Wi-Fi** に接続していれば、ETTCounter 内の **「Meta Quest を検出」** ボタンで自動検出できます。
> また、まだ一度もプレイしていない場合は、数球ボールを打つとログファイルが作られます。

---

### ステップ 2：ETTCounter をインストールする

- **Meta Quest / Android の場合**
  1. [GitHub Releases（ダウンロードページ）](https://github.com/jinyongnan810/ETTCounter/releases) を開きます。
  2. お使いの端末に合った `.apk` ファイルをダウンロードしてインストールします。
     - **Meta Quest 用：** `ETTCounter-metaquest-v○.○.○.apk`（SideQuest や Quest 内のファイルマネージャーからインストール）
     - **Android 用：** `ETTCounter-android-v○.○.○.apk`（Android 端末で開いてインストール）
  3. インストール後は、アプリ内の **設定（歯車アイコン）→ アップデートを確認** から新しいバージョンへの更新ができます。
- **iPhone / iPad の場合**（App Store からダウンロード）

  <a href="https://apps.apple.com/app/ettcounter/id6841725526">
    <img src="https://tools.applemediaservices.com/api/badges/download-on-the-app-store/black/ja-jp?size=250x83" alt="App Storeからダウンロード" height="44">
  </a>

---

### ステップ 3：接続して同期する

#### Meta Quest で使う場合
1. **Eleven Table Tennis** をプレイします（または開いたままにします）。
2. **ETTCounter** を開くと自動で同期が始まります。
3. 手動で最新データを取り込みたいときは、画面を**下にスワイプ（引っ張る）**してください。

#### Android / iPhone / iPad で使う場合
1. スマホ・タブレットと Meta Quest が**同じ Wi-Fi** に接続されていることを確認します。
2. Meta Quest 側で **Eleven Table Tennis** を起動し、**Logging Enabled** と **File Sharing** を有効にしておきます。
3. スマホ・タブレットで **ETTCounter** を開き、**「Meta Quest を検出」** をタップして Wi-Fi 上の Quest を自動検出します。
   - **iPhone / iPad の場合：** 初回に「ローカルネットワークへのアクセス」を求める確認が表示されたら、**「許可」** をタップしてください。
4. 検出された接続先は保存され、以降の再試行や同期ではその接続先をそのまま使います（再スキャンは手動操作時のみ行います）。画面を**下にスワイプ（引っ張る）**すると最新の記録が取り込まれます。

---

## 困ったとき（よくある質問）

### Q. 「接続できません」「未接続（Offline）」と表示されます
次を順番に確認してください。

1. **Meta Quest で Eleven Table Tennis が起動していますか？**
   データ共有機能は ETT が動いている間だけ動作します。Quest がスリープ状態のときは接続できません。
2. **ETT 側の 2 つの設定がオンになっていますか？**
   ステップ 1 の `Logging Enabled` と `File Sharing → Start Sharing` を確認してください。
3. **同じ Wi-Fi につながっていますか？**（スマホ・タブレット版）
   スマホがモバイル回線（4G/5G）やゲスト用 Wi-Fi になっていると接続できません。Quest と同じ自宅 Wi-Fi に接続してください。
4. **Quest の IP アドレスが変わっていませんか？**（スマホ・タブレット版）
   Wi-Fi をつなぎ直すと IP アドレスが変わることがあります。ETT を起動した状態で警告バナーの **「再スキャン」**（または右上の **設定 → Wi-Fi を再スキャン**）を実行してください。
5. **iPhone / iPad でローカルネットワークがオフになっていませんか？**
   iOS の **設定 → プライバシーとセキュリティ → ローカルネットワーク → ETTCounter** がオンになっているか確認してください。

### Q. 「接続済みですがログがありません」と表示されます
設定をオンにした直後はまだログが作られていません。Eleven Table Tennis で数球ボールを打ってから、ETTCounter の画面を下にスワイプして再同期してください。

### Q. 保存したデータを消したいときは？
画面右上の **設定（歯車アイコン）→ 履歴を削除 → 削除する** で、端末内に保存されたすべてのデータを削除できます。

### Q. 対戦相手の利き手が表示されない／セット数が 1-0 のままになる試合があります
Eleven Table Tennis 側が出力するログ仕様によるものです（たとえば Pico ヘッドセットの相手はログに利き手情報が含まれず、まれに最終ポイントの記録前に試合終了ログが出ることがあります。勝敗の判定自体は正しく記録されます）。

---

## プライバシーと免責事項

- **完全ローカル保存：** 個人情報やプレイデータの外部サーバーへの送信・収集・広告表示は一切行いません。詳しくは [プライバシーポリシー](privacy-policy-jp.md) をご覧ください。
- **非公式プロジェクト：** ETTCounter はオープンソースの非公式・非営利コンパニオンアプリであり、For Fun Labs、Eleven Table Tennis、Meta とは一切関係ありません。
- **ライセンス：** [MIT License](LICENSE) のもとで公開されています。

---

<details>
<summary>開発者向け情報（ソースコード・仕様書）</summary>

- Android 版：[android/readme-jp.md](android/readme-jp.md)
- Meta Quest 版：[metaquest/readme-jp.md](metaquest/readme-jp.md)
- iOS 版：[ios/](ios/)
- ログ解析仕様：[docs/specs/log-mapping-jp.md](docs/specs/log-mapping-jp.md)
- Meta Quest LAN 自動検出仕様：[docs/specs/quest-lan-discovery-jp.md](docs/specs/quest-lan-discovery-jp.md)

</details>
