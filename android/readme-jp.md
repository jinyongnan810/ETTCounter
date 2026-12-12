# ETTCounter (Android)

[English README (readme.md)](readme.md)

**ETTCounter for Android** は、スマートフォン・折りたたみ端末・タブレット向けのコンパニオンアプリです。同じ Wi-Fi 上の Meta Quest で動作している **Eleven Table Tennis（ETT）** に接続し、打球数・サーブ・練習・試合の分析データを表示します。

---

## セットアップ

1. **Android 端末** と **Meta Quest** が **同じ Wi-Fi ネットワーク** に接続されていることを確認します。
2. Meta Quest 側で **Eleven Table Tennis** を開き、以下の 2 つの設定を有効にします：
   - **設定 → 詳細 → ログ**（`Settings → Advanced → Logging`）
   - **設定 → 詳細 → ネットワーク**（`Settings → Advanced → Network`）
3. Android 版 **ETTCounter** を開き、**「Meta Quest を検出」** をタップして同じ Wi-Fi 上の Quest（ポート `8090`）をスキャンします。
4. 検出された接続先は保存され、以降は同じ接続先へ同期します。Quest の IP が変わった場合は **設定** の **Wi-Fi を再スキャン** から手動で再検出できます。

---

## ビルド＆インストール

```sh
make build
make install
```
