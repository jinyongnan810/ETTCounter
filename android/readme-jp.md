# ETTCounter (Android)

[English README (readme.md)](readme.md)

**ETTCounter for Android** は、スマートフォン・折りたたみ端末・タブレット向けのコンパニオンアプリです。同じ Wi-Fi 上の Meta Quest で動作している **Eleven Table Tennis（ETT）** に接続し、打球数・サーブ・練習・試合の分析データを表示します。

---

## セットアップ

1. **Android 端末** と **Meta Quest** が **同じ Wi-Fi ネットワーク** に接続されていることを確認します。
2. Meta Quest 側で **Eleven Table Tennis** を開き、以下の 2 つの設定を有効にします：
   - **設定 → 詳細 → ログ**（`Settings → Advanced → Logging`）
   - **設定 → 詳細 → ネットワーク**（`Settings → Advanced → Network`）
3. Android 版 **ETTCounter** を開き、**Meta Quest の Wi-Fi IP アドレス**（例: `192.168.1.45`、ポート `8090` は自動補完・`ip:port` 指定も可）を入力します。
4. **接続して同期** をタップします。IP アドレスは後から **設定** でいつでも変更できます。

---

## ビルド＆インストール

```sh
make build
make install
```
