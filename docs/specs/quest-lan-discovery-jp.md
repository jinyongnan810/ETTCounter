# Meta Quest LAN 自動検出仕様

本ドキュメントでは、手動での IP アドレス入力なしに **Android** および **iOS** 版 **ETTCounter** がローカル Wi-Fi 上の Meta Quest（Eleven Table Tennis 内蔵 `FileShareManager` HTTP サーバー、ポート `8090`）を検出する仕組みを定義する。

本仕様は [QuestLanScanner.kt](../../common/src/main/java/com/ettcounter/common/sync/QuestLanScanner.kt)、[MainViewModel.kt](../../common/src/main/java/com/ettcounter/common/ui/MainViewModel.kt)、[QuestLanScanner.swift](../../ios/ETTCounter/ETTCounter/Sync/QuestLanScanner.swift)、および [ETTCounterStore.swift](../../ios/ETTCounter/ETTCounter/Store/ETTCounterStore.swift) の現行実装に基づく。

---

## 1. 背景と設計方針

- **ETT 側で IP が非表示になるケースへの対応:** Eleven Table Tennis（以下 ETT）の File Sharing 画面で IP アドレスが表示されなくなった場合でも、ユーザーが Quest の IP を調べて手入力せずに接続できるようにする。
- **mDNS / UDP ブロードキャストではなくサブネット HTTP プローブを採用する理由:**
  - ETT の `FileShareManager`（ポート `8090`、`Server: Mono-HTTPAPI/1.0`）は mDNS / Bonjour サービスを広告しておらず、Quest OS も一般家庭のルーター環境で `.local` ホスト名解決が安定しない。
  - iOS では、ローカル IPv4 アドレスへの TCP / HTTP 接続は既存の `NSAllowsLocalNetworking = true` と通常のローカルネットワーク権限（`NSLocalNetworkUsageDescription`）で動作し、Apple の特別なマルチキャスト許可（`com.apple.developer.networking.multicast`）を必要としない。
- **手動スキャン限定（再試行時はスキャンしない）:**
  - アプリ復帰や「再試行」のたびに全 IP を走査すると、ETT 未起動時や Quest スリープ時に毎回スキャン待ちと通信負荷が発生する。
  - そのため、**自動同期・画面引っ張り更新・警告バナーの「再試行」は保存済み接続先のみへアクセス**し、サブネット全走査はユーザーの明示的なタップ（**Meta Quest を検出** / **再スキャン** / **Wi-Fi を再スキャン**）時にのみ実行する。

---

## 2. プラットフォーム別の接続先解決

| プラットフォーム | 検出・接続方式 | 接続先保存先 | デフォルトポート |
| --- | --- | --- | --- |
| **Meta Quest** | 固定ループバック（`http://127.0.0.1:8090`、`requiresRemoteQuestHost = false`）。LAN スキャンなし | なし | `8090` |
| **Android** | `QuestLanScanner`（`OkHttpClient` + `NetworkInterface`）を手動実行 | `QuestEndpointStore`（DataStore `quest_host_input`） | `8090` |
| **iOS** | `QuestLanScanner`（`URLSession` + Darwin `getifaddrs`）を手動実行 | `UserDefaults`（`quest_host_input`） | `8090` |

---

## 3. 検出フロー全体

```mermaid
flowchart TD
    Tap["ユーザーが「Meta Quest を検出 / 再スキャン」をタップ"] --> Guard{"スキャン実行中？"}
    Guard -- Yes --> Ignore["重複タップを無視"]
    Guard -- No --> CancelSync["進行中の同期をキャンセル<br/>discoveryState = Scanning"]
    CancelSync --> Enum["LanSubnetCalculator.buildCandidateIps()"]
    Enum --> Empty{"候補IPが空？"}
    Empty -- Yes --> NoWifi["NoWifiNetwork を返却<br/>(保存済みIPは維持)"]
    Empty -- No --> Platform{"プラットフォーム"}
    Platform -- iOS --> Preflight["非ゲートウェイIP(.1/.254除外)へ<br/>NWConnection で権限確認"]
    Preflight --> Denied{"権限判定"}
    Denied -- 拒否 --> LNDenied["localNetworkDenied 設定<br/>設定を開くカードを表示"]
    Denied -- ダイアログ終了 --> ReProbe["新しい NWConnection で再判定"]
    ReProbe --> Denied
    Denied -- 許可 --> Sweep["並列数上限 32 で全候補をスキャン<br/>最初の一致またはLAN拒否で停止"]
    Platform -- Android --> Sweep
    Sweep --> Match{"ETT サーバー<br/>検出？"}
    Match -- Yes --> Found["IPを保存・バナー非表示解除<br/>Found 設定後に syncNow() 実行"]
    Match -- No --> NotFound["NotFound を返却<br/>(保存済みIPは維持)"]
```

---

## 4. サブネット候補 IP の算出 (`LanSubnetCalculator`)

Android・iOS ともにアクティブな非ループバック IPv4 インターフェースを取得し、`buildCandidateIps(interfaces, priorityHost)` で探索対象リストを生成する。

1. **インターフェースのフィルタリングと優先順位付け:**
   - ループバック、リンクローカル（`169.254.x.x`）、および仮想・モバイル回線・VPN 系インターフェースを除外する。
     - **Android:** `rmnet`, `ccmni`, `pdp`, `tun`, `tap`, `ppp`, `lo` プレフィックスを除外し、`wlan`, `eth`, `ap`, `en`, `bridge` かつ RFC 1918 プライベート IPv4（`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`）を最優先に並べる。
     - **iOS:** `IFF_UP | IFF_RUNNING`（`IFF_LOOPBACK` 除外）のみ対象とし、`pdp_ip`, `utun`, `ipsec`, `ppp`, `lo`, `awdl`, `llw` を除外、`en0`（次いで `en*`, `bridge*`, `ap*`）かつ RFC 1918 プライベート IPv4 を最優先に並べる。
   - プレフィックス長 `1..30` のインターフェースのみ対象とし、有効な LAN インターフェースが無い場合は即座に `NoWifiNetwork` を返す。
2. **サブネットマスクのクランプ:**
   - スキャン対象のプレフィックス長は `[24, 30]` にクランプする（`/24` 未満の広いサブネットでも `/24` 相当の最大 254 ホストに制限）。
   - ネットワークアドレス、ブロードキャストアドレス、自端末のローカル IP を除外し、重複排除して順序を保持する。
3. **保存済み IP の優先配置:**
   - `priorityHost`（前回保存された IPv4 アドレス）が有効な IPv4 で候補内に存在する場合、先頭（インデックス `0`）に移動する。

---

## 5. プローブ実行・タイムアウト・早期キャンセル

| 項目 | Android (`QuestLanScanner.kt`) | iOS (`QuestLanScanner.swift`) |
| --- | --- | --- |
| **HTTP クライアント** | `OkHttpClient`（`retryOnConnectionFailure = false`） | Ephemeral `URLSession`（`sweepSession`）+ 直接 `NWConnection` 権限ゲート |
| **権限ゲート** | 不要（LAN アクセス許可ダイアログなし） | スキャン前に非ゲートウェイ候補（`.1`/`.254` 除外、例: `.2`）へ `NWConnection` 接続 |
| **スキャンタイムアウト** | 接続 `500ms` / 読込 `700ms` / 全体 `1000ms` | リクエスト `1.2s` / リソース `1.5s`（`waitsForConnectivity = false`, `httpMaximumConnectionsPerHost = 2`） |
| **最大同時実行数** | `32`（`Dispatchers.IO` 上の `Semaphore(32)`） | `32`（`TaskGroup` スライディングウィンドウ） |
| **早期終了** | `CompletableDeferred` + 最初の一致で `scanJob.cancel()` | 最初の一致または `localNetworkDenied` 検出で `group.cancelAll()` |

### iOS のローカルネットワーク権限ダイアログ対策

iOS ではデフォルトゲートウェイ／ルーター IP（`192.168.11.1` など）への通信はローカルネットワーク権限が未選択または拒否状態でも許可される（`Path is satisfied`）ため、`.1` を権限確認に使うとダイアログが出ないまま後続の 32 並列 `sweepSession` がすべて `-1009 (Local network prohibited)` で失敗してしまう。

初回タップ 1 回で権限確認からスキャン完了まで通すため、[QuestLanScanner.swift](../../ios/ETTCounter/ETTCounter/Sync/QuestLanScanner.swift) の `checkLocalNetworkPermission` と `ETTCounterStore` は以下を行う。

- `.1` と `.254` を除いた候補 IP（例: `192.168.11.2`）に対して直接 `NWConnection` を開始し、`.preparing` を許可済みとみなさずに待機することで iOS のローカルネットワーク権限ダイアログを即座に表示させる。
- 初回ダイアログ解決前（`hasPromptedLocalNetwork == false` / `expectSystemPrompt`）は、システムダイアログ表示までの遅延で背後に拒否エラーを出したり HTTP スイープを先行開始しないよう、拒否検出時は `1.8s` × 最大 5 回（未確定状態は初回のみ再プローブ）で待機し、ダイアログ表示中（`UIApplication.shared.applicationState != .active`）はタイマーを一時停止する。
- ダイアログを閉じてフォアグラウンド復帰した際も、`ETTCounterStore.onForeground()` は実行中の `activeScanTask` や確定済み `.localNetworkDenied` 状態を `.hostNotConfigured` で上書きしない。
- ダイアログ終了（`promptDismissed`）直後に新しい `NWConnection` で即座に再判定し、「許可」なら同一タップのまま 32 並列スキャンを実行、「許可しない」なら `.localNetworkDenied` を返して「設定を開く」付きカード（`LocalNetworkDeniedCard`）を表示する。
- さらに `sweepSession` 側のエラーも `LocalNetworkDiagnostics.isLocalNetworkDeniedError` で監視し、`Local network prohibited`（`-1009`）を検出した時点で即座にスキャンを停止して `.localNetworkDenied` を返す。

---

## 6. ETT `FileShareManager` のフィンガープリント判定

同じ LAN 上の別機器がポート `8090` を使っていても誤検出しないよう、`isEttFileShareHost(host, port)` で応答内容を検証する。

1. `GET http://<host>:8090/getListing?path=logs` を送信する。
2. レスポンスを以下の基準で判定する。
   - **HTTP `200–299` かつ `"output"` 配列を含む JSON オブジェクト**（`{"output": [...]}` スキーマ）→ **一致**（`ValidEttJson`）。
   - **HTTP `404` かつ `Server` ヘッダーに `Mono-HTTPAPI` を含む**（大小文字無視）→ **一致**（`NotFoundWithMonoHeader`。File Sharing は有効だが `logs/` フォルダ未作成の状態に対応）。
   - **`Mono-HTTPAPI` ヘッダー無しの `404`**（`NotFoundGeneric`）→ フォールバックとして `GET http://<host>:8090/getListing?path=` を 1 回だけ確認し、`200–299` + `"output"` 配列または `404` + `Mono-HTTPAPI` の場合のみ **一致** とする。
   - その他のステータスコード・任意 JSON/HTML・I/O エラー → **不一致**。

---

## 7. 状態遷移と不変条件

### 検出状態 (`QuestDiscoveryState`)

| 状態 | トリガー | UI 表示 |
| --- | --- | --- |
| `Idle` | 初期状態、バックグラウンド中断後、または `clearAllHistory()` 後 | 未接続時は **Meta Quest を検出**、保存済み時は **Wi-Fi を再スキャン** |
| `Scanning` | **Meta Quest を検出** / **再スキャン** / **Wi-Fi を再スキャン** の手動タップ | ボタン無効化（**Wi-Fi をスキャン中…**）または上部バナー（**Wi-Fi 上の Meta Quest を検索中…**） |
| `Found(endpointDisplay)` | ETT `FileShareManager` の応答を確認 | IP 保存・オンボーディング/設定ダイアログを閉じ・非表示フラグを解除して `syncNow()` を実行 |
| `NotFound` | スキャン完了後、一致ホストなし | エラー文言（`discovery_not_found`）表示、ボタンは **再スキャン** へ変化 |
| `NoWifiNetwork` | 利用可能な LAN IPv4 インターフェースなし | エラー文言（`discovery_no_wifi`）表示、ボタンは **再スキャン** へ変化 |
| `LocalNetworkDenied` *(iOS)* | プリフライト時にローカルネットワーク権限が拒否された | `LocalNetworkDeniedCard`（「設定を開く」＋「再試行」）を表示 |

### 厳守される不変条件

1. **リトライ・復帰時にスキャンしない:** `onForeground()`、`syncNow()`、`refreshNow()`、および警告バナーの **再試行** は決して `scanForQuest()` を呼ばない。
2. **再スキャン失敗時に既存 IP を消さない:** 既に接続先が保存された状態で Quest がオフラインのときに手動で **再スキャン** が失敗しても、保存済みの `questHostInput` は保持されるため、後から ETT を起動して **再試行** するだけで再接続できる。
3. **ライフサイクル遷移時のキャンセル:** `onBackground()` と `clearAllHistory()` は進行中のスキャンジョブ/タスクをキャンセルし、`Scanning` を `Idle` に戻す。
4. **アップデート互換性:** 旧バージョンから保存済みの `quest_host_input` を引き継いでいる環境では、アップデート後も再スキャンを強制せずそのまま同期を継続する。
