# ETTCounter ログ・データマッピング仕様

Eleven Table Tennis（以下 ETT）が出力する生ログファイル（`ALL-*.log`）から、アプリ内の解析モデル・永続化ストレージ（Room / SwiftData）・UI 表示項目へどのようにデータが変換・マッピングされるかを定義する。

本仕様は Android / Meta Quest（`common/` 共通 Kotlin モジュール）および iOS（`ios/ETTCounter/` Swift 実装）の現行実装に基づく。

---

## 1. 全体データフロー

```mermaid
flowchart LR
    ETT["ETT FileShareManager<br/>/getListing?path=logs<br/>/downloadFile?path=..."] --> Dir["HttpDirectoryParser<br/>(RemoteLogFile一覧)"]
    Dir --> Sync["HttpLogSyncManager<br/>(Range増分取得 + ウォーターマーク)"]
    Sync --> Parser["EttLogParser<br/>(行単位ステートマシン)"]
    Parser --> Classifier["StrokeClassifier<br/>(物理ベクトル -> 打球分類)"]
    Classifier --> Parser
    Parser --> Batch["ParserOutput<br/>(Batchデルタ + 状態)"]
    Batch --> DB["永続化層<br/>Android/Quest: Room v7 (SQLite)<br/>iOS: SwiftData"]
    DB --> Agg["集計モデル<br/>PeriodCountStats / MatchSummaryRow<br/>FreePracticeSummaryRow"]
    Agg --> UI["UI画面<br/>Today / History<br/>FreePracticeDetail / MatchDetail"]
```

### 接続エンドポイント（プラットフォーム別）

| プラットフォーム | 接続先解決 | デフォルトポート |
| --- | --- | --- |
| **Meta Quest** | 固定 `http://127.0.0.1:8090`（`requiresRemoteQuestHost = false`） | `8090` |
| **Android** | 手動 Wi-Fi LAN スキャン（[quest-lan-discovery-jp.md](quest-lan-discovery-jp.md)）で検出し `QuestEndpointStore` (DataStore) に保存、`QuestEndpointFormatter.parse()` で解決 | `8090` |
| **iOS** | 手動 Wi-Fi LAN スキャン（[quest-lan-discovery-jp.md](quest-lan-discovery-jp.md)）で検出し `UserDefaults` (`quest_host_input`) に保存、`QuestEndpointFormatter.parse()` で解決 | `8090` |

---

## 2. ログファイル発見・時刻・ウォーターマーク管理

### 2.1 ファイル名と開始時刻

- **対象ディレクトリ一覧:** `GET /getListing?path=logs`（JSON `{"output": [...]}`。フォールバックとして HTML 一覧パーサも保有）
- **対象ファイル名パターン:** `ALL-MM.dd.yyyy.h.mm.ss.a.log`（例: `ALL-11.24.2026.7.20.40.PM.log`）
- **抽出データ (`RemoteLogFile`):**
  - `fileName` → `ingested_files.fileName` (PK)
  - `fileStartTimeMs` → `MM.dd.yyyy.h.mm.ss.a` を端末のローカルタイムゾーン（`ZoneId.systemDefault()` / `TimeZone.current`）で Epoch ミリ秒へ変換
  - `sizeBytes` → 前回 `lastByteOffset` と一致すれば未更新とみなしダウンロードをスキップ

### 2.2 行プレフィックスとタイムスタンプ

ログ行先頭のブラケットから時刻・経過時間・フレーム番号を抽出する。

```text
[11/24/2026 19:25:21][280615,32424][GameLogic]...
 ^^^^^^^^^^^^^^^^^^^  ^^^^^^ ^^^^^
 wallTimeMs           elapsed frame
```

- `wallTimeMs`: `MM/dd/yyyy HH:mm:ss` をローカルタイムゾーンで Epoch ミリ秒へ変換（プレフィックスがない行は直前の `lastWallTimeMs`、初期値は `fileStartTimeMs` を継承）
- `elapsedMs`, `frame`: 第2ブラケット `[elapsedMs,frame]` から取得（存在しない行は直前の値を継承）
- **カレンダーバケット (`TimeBucketFormatter`):**
  - `localDate`: `yyyy-MM-dd`
  - `localWeek`: `yyyy-Www`（ISO-8601 週番号）
  - `localMonth`: `yyyy-MM`
  - 年集計キー: `SUBSTR(localDate, 1, 4)`（Android/Quest SQL）または `String(localDate.prefix(4))`（iOS）

### 2.3 増分同期と重複排除ウォーターマーク (`ingested_files`)

`HttpLogSyncManager` は `Range: bytes=<lastByteOffset>-` で追記分のみを取得する（ファイル縮小や HTTP 416 の場合はオフセット 0 から再読込し、ウォーターマーク比較で重複出力を抑止する）。

| カラム (`ingested_files` / `IngestedFileRecord`) | 由来・更新元 | 用途 |
| --- | --- | --- |
| `fileName` (PK) | `RemoteLogFile.fileName` | ログファイル識別子 |
| `fileStartTimeMs` | ファイル名から解析（取得不可時は現在時刻） | 時系列ソート |
| `lastByteOffset` | `offset + bytesConsumed`（改行 `\n` 完了行まで） | 次回 HTTP `Range` 再開位置 |
| `lastWallTimeMs` | 最終処理行の `wallTimeMs` | 再読込時重複排除ウォーターマーク |
| `lastElapsedMs` | 最終処理行の `elapsedMs` | 再読込時重複排除ウォーターマーク |
| `lastFrame` | 最終処理行の `frame` | 再読込時重複排除ウォーターマーク |
| `lastPaddleHand` | `"paddleHand"` 行（次ファイルへ引き継ぎ） | 利き手 (`RIGHT` / `LEFT`) |
| `lastTableSide` | `MoveUserIntoPosition(...)`（次ファイルへ引き継ぎ） | テーブル側 (`SIDE_A` / `SIDE_B` / `SPECTATOR`) |
| `isFinalized` | 最新ファイル以外、または `[Info]Closed file at` 検出で `true` | 完了済み旧ログの再読込スキップ |
| `updatedAtMs` | 同期コミット時の時刻 | 管理用メタデータ |
| `lastLocalPlayerId` | `"Authenticated"` JSON の `user.Id`（次ファイルへ引き継ぎ） | 試合勝敗・`RoundScores` 配列の自プレイヤー特定 |
| `lastLocalPlayerName` | `"Authenticated"` JSON の `user.UserName`（次ファイルへ引き継ぎ） | 自プレイヤー名特定・Trackables 除外 |
| `activeMatchId` | `MatchCreated` 〜 `MatchFinished` 間の `Id` | ファイル途中再開時の試合コンテキスト維持 |
| `activeOpponent` | `MatchCreated` の相手プレイヤー名 | 同上 |
| `activeOpponentElo` | `MatchCreated` の相手 ELO | 同上 |
| `activeOpponentHand` | `[Trackables-Info]` で検出した相手利き手 | 同上 |

---

## 3. ログ行パターンとマッピング一覧

`EttLogParser.isRelevantLine()` は以下のパターンを含む行（および直後に続く `MyCollision` のインデント継続行）のみを処理対象とする。

### 3.1 セッション環境・プレイヤー情報

| ログ行パターン | 抽出フィールド | マッピング先（パーサー状態 / DB） | 備考 |
| --- | --- | --- | --- |
| `application version -- <ver>` | 先頭トークン | `ParserOutput.appVersion` | メモリ上の出力のみ（DB非保存） |
| `"paddleHand"` | `"Right"` / `"Left"`（大小文字無視） | `detectedHand` (`DominantHand`) → `ingested_files.lastPaddleHand` | 未検出時は分類時に `RIGHT` を既定値として使用 |
| `MoveUserIntoPosition(<arg>)` | `TableSideA` / `TableSideB` / その他 | `tableSide` (`SIDE_A` / `SIDE_B` / `SPECTATOR`) → `ingested_files.lastTableSide` | Side A = 負Z側、Side B = 正Z側 |
| `GAME STATE PREV ... CURRENT <state>` | `<state>`（`ballMachine`, `echoMachine`, `FreeHit_MP`, `Match_MP`, `Match_SP`, `Home` 等） | `inSoloBallMachine`, `inEchoMachine`, `echoMachineBallActive`, `activeLocalLauncher` / `activeRemoteLaunchers` | `ballMachine` で `inSoloBallMachine = true`、`echoMachine` で `inEchoMachine = true` とし `inMirrorPractice` を解除。`echoMachine` 離脱時は `echoMachineBallActive` も解除、`Home` / `Match_*` / `LoadingMultiplayer` 遷移時にランチャー追跡をリセット |
| `EchoMachineBall` ライフサイクル（`Running collectListeners for EchoMachineBall`, `Actually destroying the fun ball component for game object: EchoMachineBall`） | — | `echoMachineBallActive` | エコーモードのボール有効状態（生成時 `true` / 破棄時 `false`）を追跡し、進行中のフリー練習ラリーをクローズ |
| `BallLauncherMesh` トラッカブル（`OnEnable Trackable Prefab:BallLauncherMesh*`, `in ReadInitBytes for trackable:BallLauncherMesh(...)`, `UnregisterTrackablePrefab called on BallLauncherMesh`, `Destroying prefab with id:... name:BallLauncherMesh`） | ローカル／リモート `<owner>` と初期 `pos` | `activeLocalLauncher`, `activeRemoteLaunchers`, `remoteLauncherPositions` | カスタムルーム (`FreeHit_MP`) での自前／他者 `BallLauncherMesh` を識別し `inMirrorPractice` を解除 |
| `Model(` を含む行（例: `[Trackables-Info]OnEnable Trackable Prefab:Quest3TouchLeftModel(hihoney)`） | `LeftModel(<owner>)` → `RIGHT`<br>`RightModel(<owner>)` → `LEFT` | `opponentHandsByName[owner]`<br>`owner == currentOpponent` なら `currentOpponentHand` → `ingested_files.activeOpponentHand`, `matches.opponentHand` | 相手が片手でパドルを持つと、**非パドル側（空いている手）のコントローラーPrefab名**がログに出力されるため `LeftModel` = 右利き、`RightModel` = 左利きと逆転マッピングする。`owner` が空・`"Clone"`・`localPlayerName` は除外 |
| `[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]` + `"Authenticated"` | `data[0].user`（またはルート `user`）の `Id`/`id`, `UserName`/`userName` | `localPlayerId` → `ingested_files.lastLocalPlayerId`<br>`localPlayerName` → `ingested_files.lastLocalPlayerName` | `MatchCreated`/`MatchFinished`/`Snapshot` で自プレイヤーを特定する基準 |
| `[Info]Closed file at` | — | 進行中のフリー練習ラリーを確定クローズし `closedFileSeen = true` | `ingested_files.isFinalized = true` |

### 3.2 試合ライフサイクル・スコア

| ログ行パターン | 抽出フィールド | マッピング先 (`matches` / `MatchBatchUpdate`) | 備考 |
| --- | --- | --- | --- |
| `[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]` + `key == "MatchCreated"` | `Id`, `Ranked`, `Players[]` (`userName`/`UserName`/`censoredName`, `userId`/`UserId`/`Id`, `CurrentELO`/`ELO`, `Team`), `HomeUserId`, `AwayUserId` | `activeMatchId = Id`<br>`matches.matchId`, `localDate/Week/Month`, `opponentName`, `opponentElo`, `opponentHand`, `isRanked`, `startedAtMs`, `endedAtMs` | 開始時に進行中のフリー練習ラリーをクローズ。`localPlayerId`/`localPlayerName` が判明していて参加者リストに不在（`localTeam < 0`）のカスタムルーム他者試合は無視する。それ以外は `gameState = PRE_POINT`、アクティブ状態遷移まで `isMatchPointDead = true` に初期化 |
| `Snapshot reads` かつ `"RoundScores"`（例: `Snapshot reads: {...}` / `FullSnapshot reads {...}`） | `MatchId`, `PlayerIds[]`, `PlayerNames[]`, `RoundScores[[p0,p1], ...]` | `matches.localSetsWon`, `matches.opponentSetsWon`, `matches.roundScores`（`local-opponent` 表記、例: `"11-8, 11-9"`） | `PlayerIds`/`PlayerNames` から `localIdx` を解決し（自プレイヤー不在のスナップショットは無視）、`local-opponent` 順に正規化。`0-0` セットは除外、`max >= 11 && |diff| >= 2` でセット取得数を算出。また、直前スナップショットとの合計得点差が 1 点かつ未確定ショットが残っている場合、**スナップショット差分でポイント勝敗を補完確定**する |
| `[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]` + (`key == "MatchFinished"` または `msgType == "Response" && State == "Completed" && Rounds あり`) | `Id`, `Ranked`, `Winner`, `Players[]`, `HomeUserId`, `AwayUserId`, `Rounds[]` | `matches.isWinner` (`winnerSide == localTeam`), `endedAtMs`, `isRanked`, `opponentName/Elo/Hand`。`Snapshot` スコア未取得時のみ `Rounds[]`（`HomeScore`/`AwayScore`）をフォールバックとして `localSetsWon`/`opponentSetsWon`/`roundScores` に使用 | 自プレイヤー不在の他者試合（`localTeam < 0`）は無視する。`MatchFinished` 時は `activeMatchId` 等を `null` へリセットし、`gameState = NULL_STATE` に戻す。`Rounds` は最終ポイント前の値の場合があるため `Snapshot reads` を優先する |

### 3.3 ラリー状態・物理衝突・打球イベント

| ログ行パターン | 抽出条件・フィールド | 解析処理とマッピング先 |
| --- | --- | --- |
| `[GameLogic]Changing [pointRunning] from [True] to [False]` / `[False] to [True]` | `pointRunning` 遷移 | `isMatchPointDead = true` / `false`。試合中のデッドボール打球（ポイント間の球打ち等）を除外 |
| `[GameLogic]setting current state from <A> to <B>` | `<B>` の値:<br>• `PrePoint` → `PRE_POINT`<br>• `PostToss` → `POST_TOSS`<br>• `PotentialStrictFaultHeight` → `POTENTIAL_STRICT_FAULT_HEIGHT`<br>• `PostServiceHit`, `PostServiceStrictHitHeight` → `POST_SERVICE_HIT`<br>• `PostServiceBounce`, `PostServiceStrictBounceHeight`, `PotentialLet` → `POST_SERVICE_BOUNCE`<br>• `PostHit` → `POST_HIT`<br>• `PostBounce` → `POST_BOUNCE` | • `PRE_POINT`: `isMatchPointDead = true`、`pendingMpTossElapsedMs = -1`<br>• `POST_TOSS` / `POTENTIAL_STRICT_FAULT_HEIGHT`: `isMatchPointDead = false`。フリー練習なら新ラリー開始、試合中で前ポイントの未処理状態が残っていればリセット<br>• `POST_SERVICE_HIT`: 直近ショットが同フレームまたは `±25ms` 以内なら、ローカル側は `currentPointRole = SERVE` かつ直近ショットをサーブに昇格（`upgradeLatestShotToServe`）、相手側は `currentPointRole = RECEIVE` かつ相手直近ショットをサーブに昇格 |
| `[Physics-BallCollisions]..postCollisionState:{pos:(...),vel:(...),rRate:(...)}` | `pos`, `vel`, `rRate` + `elapsedMs`, `frame` | 直後の `[GameLogic] ... : MyCollision:` ブロックとペアリングするため一時バッファ（`pendingPost*`）へ保持。さらに `activeMatchId == null && (inEchoMachine || echoMachineBallActive)` の場合は（エコーモードでは `MyCollision` / `MPMatch` が発火しないため）直接 `emitClassifiedShot(...)` に `isBallMachine = true` として渡し重複排除状態を記録 |
| `[GameLogic]... : MyCollision:` + インデント行 (`position:`, `pongGameCollisionType:`) | `HitA`+`SIDE_A` または `HitB`+`SIDE_B` → **ローカル打球**<br>逆サイドの `HitA`/`HitB` → **相手打球** | ペアリング条件（`pendingPostFrame == myCollFrame` または `|pendingPostElapsedMs - myCollElapsedMs| <= 25ms`）成立時:<br>• ローカル打球: `StrokeClassifier.classify(...)` へ渡す。重複排除用に `(elapsedMs, frame, pos)` を記録。試合中で分類失敗（ネット下向きミス等）の場合は `recordUnclassifiedLocalMatchContact` で打数・`SERVE` 役割のみ記録<br>• 相手打球（フリー練習かつラリー中のみ）: `MPMatch Received` と重複せず `pos.y >= 0.20` かつ `|vel| >= 0.5` なら `freePracticeRallyShots += 1` |
| `[MPMatch]Sending ball hit to opponent: p:(...) v:(...) r:(...)` | `p` (pos), `v` (vel), `r` (rRate) | `MyCollision` と重複チェック（同フレームかつ `±25ms`、または `±25ms` かつ `|dx|<0.05 && |dz|<0.05`）に引っかからなければローカル打球として `StrokeClassifier.classify(...)` へ渡す（マルチプレイ時や `MyCollision` 非出力時の補完）。試合中の未分類接触も追跡 |
| `[MPMatch]Received ball hit from opponent: pos:(...) vel:(...) rrate:(...)`（`p:/v:/r:` も可） | `pos.y >= 0.20`、`\|vel\| >= 0.2`、かつ水平速度 `hypot(vel.x, vel.z) >= 0.10`（初期スポーン `pos:(0,-10,0)` や垂直落下パケットを除外） | • `lastHitter = OPPONENT`, `pointOpponentHitCount += 1`, `currentRallyStreak += 1`<br>• 自ショット未発生でサーブ前状態なら `currentPointRole = RECEIVE`<br>• **フリー練習:** `inFreePracticeRally && \|vel\| >= 0.5` なら `freePracticeRallyShots += 1`（分類・DB保存はしない）<br>• **試合中:** 相手側 `oppSide`（`SIDE_A↔SIDE_B`）と `oppHand`（既定 `RIGHT`）で `StrokeClassifier.classify(...)` を実行し、`matches.opp_*` 統計および `pointOpponentShots` へ蓄積 |
| `[MPMatch]Sending ball toss to opponent:` | `p:(...)`, `v:(...)`（または `pos:/vel:`） | • **ボールマシン球出し**（ソロ `ballMachine`、`BallLauncherMesh` 有効時の対岸/高速射出、または自陣向きの対岸高速射出）: `pendingMpTossElapsedMs` をクリアし進行中のフリー練習ラリーをクローズ。`tableSide != SPECTATOR` で自陣向きなら `pendingBallMachineFeedElapsedMs` をセット<br>• **通常のトス**（`y > 0.5`）: `pendingMpTossElapsedMs = elapsedMs`。フリー練習ならトス区切りラリー開始。試合中でまだ打球がなければ `currentPointRole = SERVE`, `lastHitter = LOCAL`（トス失敗・空振りフォルト検出用） |
| `[MPMatch]Received ball toss from opponent:` | `vel:(...)` または `v:(...)` の `y > 0.5` | フリー練習ならトス区切りラリー開始。試合中でまだ打球がなければ `currentPointRole = RECEIVE`, `lastHitter = OPPONENT` |

> **返球接触推定 (`MirrorSpace`) と推測的 `Local Response:` のバッファリング:**
> - **`MirrorSpace` 返球接触推定:** 通信損失等で `[MPMatch]Sending ball hit` がログに出力されない場合でも、`MirrorSpace` 側の自陣テーブル接触トレース（`pos.y >= 0.20`、`!isMatchPointDead`）によりレシーブ側の接触有無を補完する。
> - **推測的 `Local Response:` の保留・確定／取消:** `gameLogicHeld == true` の間の `[GameLogic]Local Response:` は即確定せず `pendingLocalPointResponse` に保留する。`[GameLogic]Changing [gameLogicHeld] from [True] to [False] (changeIndex:8)` または後続の返球ショットが発生した場合は**ロールバック（取消）**し、`pointRunning -> False`、`CONFIRMED_` マーカー、または `Remote Response:` 到達時に確定する。

### 3.4 ポイント終了レスポンス (`[GameLogic]Local Response:` / `Remote Response:`)

`Response:` 以降の文字列から `PongGameResponse_` プレフィックスを除去した値 `resp` に応じて処理する。

| `resp` の分類 | 具体的な値（例） | フリー練習 (`activeMatchId == null`) | マルチプレイ試合 (`activeMatchId != null`) |
| --- | --- | --- | --- |
| **継続** | `Continue` | 何もしない | 何もしない |
| **リセット（非得点）** | `Reset` | 進行中ラリーを破棄（集計しない） | ポイント状態をリセット（得点・フォルト計上なし） |
| **その他非スコアリング** | `ServiceFault_TossLow`, `Let*`, `ServiceLet*` | ラリークローズ | ポイント状態をリセット（得点・フォルト計上なし） |
| **サーブフォルト** | `ServiceFault*`（`TossLow` 除く、例: `ServiceFault_DidNotHitFarSide`, `ServiceFault_DidNotHitNearSide`） | ラリークローズ | `localWon`: `SERVE` なら `false`、`RECEIVE` なら `true`、不明時は `lastHitter == OPPONENT` |
| **ポイント勝敗確定** | `SenderWin*` / `SenderLoss*` / `ReceiverWin*` / `ReceiverLoss*`（例: `SenderWin_OpponentDidNotHit`, `SenderLoss_DidNotHitFarSide`, `SenderWin_DoubleBounce`） | ラリークローズ | `SenderWin*`: `lastHitter == LOCAL` なら勝ち<br>`SenderLoss*`: `lastHitter == OPPONENT` なら勝ち<br>`ReceiverWin*`: `lastHitter == OPPONENT` なら勝ち<br>`ReceiverLoss*`: `lastHitter == LOCAL` なら勝ち |

> **フリー練習ラリーの「トス間（Between Toss）」仕様とボールマシン分離:**
> トスまたはサーブ（`Sending/Received ball toss`, `PostToss`, `PotentialStrictFaultHeight`, サーブ打球）で開始され、かつ自プレイヤーが観戦中（`SPECTATOR`）でなく少なくとも1球打球したラリー（`freePracticeHasLocalHit`）のみが `totalRallies`、ラリー長バケット、`bestRallyStreak` に計上される。進行中ラリーは **6秒間の無操作**、`SPECTATOR` 移動、またはフリー練習モード終了でもクローズされる。
>
> **ボールマシン＆エコーモード返球（ソロ＆カスタムルーム）:** ソロ `ballMachine` モード中、ソロ `echoMachine` モード（`EchoMachineBall`）中、または自陣（`tableSide`）へ向けて発射されたボールマシン球出し（自前 `BallLauncherMesh` の `Sending ball toss` または他者 `BallLauncherMesh(<owner>)` の `Received ball hit`）から `100–2500ms` 以内のローカル打球は `isBallMachine = true`（`ballMachineCount`）として分類される。1日の `totalShots`・打球エリア/回転/打法・速度/回転ピークには含まれるが、`serveCount`・`totalRallyShots`・`totalRallies` とは分離して集計される（他プレイヤーの `Received ball hit` は除外）。

---

## 4. 物理ベクトルから打球分類へのマッピング (`StrokeClassifier`)

入力: `pos (m)`, `vel (m/s)`, `rRateDegPerSec (deg/s)`, `tableSide`, `dominantHand`, `gameState`, `isServeOverride`

### 4.1 妥当性フィルタ（1つでも満たさなければ破棄 `null`）

| ステップ | 条件 | 除外対象の例 |
| --- | --- | --- |
| 1. 高さ下限 | `pos.y >= 0.20 m` | 床バウンド、スポーン座標 |
| 2. テーブル空間範囲 | `|pos.x| <= 2.50 m` かつ `|pos.z| <= 5.00 m` | ロビーの別テーブル等 |
| 3. 球速下限 | `speedMps = |vel| >= 1.0 m/s` | 静止球への軽い接触 |
| 4. サイド決定 | `SPECTATOR` 時は `pos.z < 0 && vel.z > 0.5` → Side A、`pos.z > 0 && vel.z < -0.5` → Side B（それ以外は破棄） | 観戦中の不定方向ショット |
| 5. 前進速度 | `fwdV = (isSideA ? vel.z : -vel.z) > 0.5 m/s` | ネット方向へ向かわない後方への跳ね返り・空振り |

### 4.2 物理量・座標変換

- `sideSign = isSideA ? +1 : -1`
- `handSign = (dominantHand == RIGHT) ? +1 : -1`
- **横方向座標:** `lat = pos.x * sideSign * handSign`（常にフォアハンド側が正 `+`、バックハンド側が負 `-`）
- **サーブ判定 (`isServe`):** `isServeOverride || gameState ∈ {POST_SERVICE_HIT, POST_TOSS, POTENTIAL_STRICT_FAULT_HEIGHT}`
  - ウォームアップ中の特例 (`isServeOverride`): `gameState ∈ {NULL_STATE, PRE_POINT}` かつ直近の `Sending ball toss` から `100ms 〜 2500ms` 以内
- **回転数変換 (deg/s → rev/s):**
  - 水平飛行方向単位ベクトル `(hx, hz) = (vel.x, vel.z) / hypot(vel.x, vel.z)`
  - **ドライブ/カット回転 (`topRevPerSec`):** `(rRate.x * hz - rRate.z * hx) / 360.0`（正 = トップスピン、負 = バックスピン。クロスコート打球でも正確な直交軸回転を保持）
  - **横回転 (`sideRevPerSec`):** `(rRate.y * handSign) / 360.0`（正 = 順横/Pendulum、負 = 逆横/Reverse Pendulum）
  - **総回転量 (`totalRevPerSec`):** `|rRate| / 360.0`

### 4.3 分類カテゴリと判定しきい値

#### Wing（打球サイド、ラリー打球で集計）
| Enum | 条件 |
| --- | --- |
| `FOREHAND` | `lat > +0.10 m` |
| `MIDDLE` | `-0.10 m <= lat <= +0.10 m`（中央デッドゾーン） |
| `BACKHAND` | `lat < -0.10 m` |

#### SpinType（基本回転、ラリー打球で集計）
| Enum | 条件 (`topRevPerSec`) |
| --- | --- |
| `TOPSPIN` | `>= 30.0 rev/s`（1,800 RPM） |
| `CHOP` | `<= -15.0 rev/s`（-900 RPM） |
| `FLAT` | `-15.0 < topRevPerSec < 30.0` |

#### StrokeTier（詳細打法、ラリー打球で集計・上から順に評価）
| 優先順 | Enum | 条件 |
| --- | --- | --- |
| 1 | `HEAVY_LOOP` | `topRevPerSec >= 100.0 rev/s`（6,000 RPM） |
| 2 | `HEAVY_CHOP` | `topRevPerSec <= -40.0 rev/s`（-2,400 RPM） |
| 3 | `PUSH_LIGHT_CHOP` | `topRevPerSec <= -15.0 rev/s`（-900 RPM） |
| 4 | `FAST_DRIVE` | `speedMps >= 12.0 m/s`（約 43.2 km/h） |
| 5 | `LIGHT_TOPSPIN` | `topRevPerSec >= 30.0 rev/s`（1,800 RPM） |
| 6 | `FLAT_BLOCK` | 上記以外 |

#### ServeType（サーブ9種、`isServe == true` 時に判定）
しきい値 `20.0 rev/s`（1,200 RPM）を用いて `sideRevPerSec`（`>= +20`: Pendulum / `<= -20`: Rev Pendulum / 中間: 横回転なし）と `topRevPerSec`（`>= +20`: Topspin / `<= -20`: Backspin / 中間: 縦回転なし）を組み合わせる。

| `sideRevPerSec` \ `topRevPerSec` | `>= +20` (Topspin) | `-20 < top < +20` | `<= -20` (Backspin) |
| --- | --- | --- | --- |
| `>= +20` (Pendulum) | `PENDULUM_TOPSPIN` | `PENDULUM_SIDESPIN` | `PENDULUM_BACKSPIN` |
| `<= -20` (Rev Pendulum) | `REV_PENDULUM_TOPSPIN` | `REV_PENDULUM_SIDESPIN` | `REV_PENDULUM_BACKSPIN` |
| `-20 < side < +20` | `TOPSPIN` | `FLAT` | `BACKSPIN` |

#### ServeSpinTier（サーブ回転強度3種、`isServe == true` 時に判定）
| Enum | 条件（`|topRevPerSec|` または `|sideRevPerSec|`） |
| --- | --- |
| `HEAVY` | どちらか一方が `>= 40.0 rev/s`（2,400 RPM） |
| `LIGHT` | どちらか一方が `>= 20.0 rev/s`（1,200 RPM、かつ両軸 `< 40.0`） |
| `FLAT` | 両軸とも `< 20.0 rev/s` |

---

## 5. データベース永続化マッピング

生ショット行・生ポイント行は保存せず（ADR `0001`）、事前集計された日次フリー練習・試合単位レコードのみを保持する。

### 5.1 プラットフォーム間の永続化形式の違い

| 項目 | Android / Meta Quest (`EttCounterDatabase` v9) | iOS (SwiftData) |
| --- | --- | --- |
| DB エンジン | SQLite via Room (`ettcounter.db`) | SwiftData (`ModelContainer`) |
| 集計構造体の格納 | `@Embedded` により**ネイティブ `INTEGER`/`REAL` カラム**へフラット展開（SQL で直接 `SUM`/`MAX` 集計） | `SessionStats` / `PointWinStats` / `ShotCategoryWinStats` を `JSONEncoder` で `Data` 列へ保存し、`ETTCounterStore` がメモリ上で集計 |
| 更新方式 | `@Transaction commitParsedBatch` で既存行読込 → `mergeWith` → `@Upsert` | `ETTCounterStore.commitParsedBatch` で `FetchDescriptor` 読込 → `mergeWith` → `modelContext.save()` |

### 5.2 テーブル／モデル対応

1. **`free_practice_days` (`FreePracticeDayEntity` / `FreePracticeDayRecord`)**
   - キー: `localDate` (PK), `localWeek`, `localMonth`
   - 格納統計: `stats: SessionStatsEmbedded` / `SessionStats`（非試合時のローカル打球 + トス区切りラリー長）
2. **`matches` (`MatchEntity` / `MatchRecord`)**
   - キー: `matchId` (PK), インデックス: `localDate`, `localWeek`, `localMonth`, `startedAtMs`, `opponentName`
   - メタデータ: `opponentName`, `opponentElo`, `opponentHand`, `isRanked`, `isWinner`, `localSetsWon`, `opponentSetsWon`, `roundScores`, `startedAtMs`, `endedAtMs`
   - ローカル統計: `stats` (`SessionStats`), `pointWins` (`PointWinStats`), `shotWins` (`ShotCategoryWinStats`)
   - 相手統計: `opponentStats` (`opp_` プレフィックス), `opponentShotWins` (`opp_` プレフィックス)

### 5.3 集計構造体フィールド対応

#### `SessionStatsEmbedded` / `SessionStats`
| カテゴリ | フィールド | 計算ルール |
| --- | --- | --- |
| 打球数 | `serveCount`, `totalRallyShots`, `ballMachineCount` | `isServe == true` なら `serveCount + 1`、`isBallMachine == true` なら `ballMachineCount + 1`、それ以外は `totalRallyShots + 1`。`totalShots = serveCount + totalRallyShots + ballMachineCount` |
| Wing / Spin / StrokeTier | `forehandCount`, `middleCount`, `backhandCount`, `topspinCount`, `chopCount`, `flatCount`, `heavyLoopCount`, `lightTopspinCount`, `fastDriveCount`, `flatBlockCount`, `pushLightChopCount`, `heavyChopCount` | **非サーブ打球（`totalRallyShots + ballMachineCount`）のみ**加算 |
| ServeType / ServeSpinTier | サーブ9種カウンタ・サーブ強度3種カウンタ | **サーブ (`isServe == true`) のみ**加算 |
| 速度・回転ピーク | `sumRallySpeedMps` (`Double`), `maxSpeedMps`, `maxTopRevPerSec`, `maxBackRevPerSec`, `maxSideRevPerSec` | `sumRallySpeedMps` と `maxSpeedMps` は非サーブ打球（`totalRallyShots + ballMachineCount`）で更新。`maxTopRevPerSec`、`maxBackRevPerSec`（`-topRevPerSec`）、`maxSideRevPerSec`（`abs(sideRevPerSec)`）は**全打球**を含む。`avgSpeedMps = sumRallySpeedMps / (totalRallyShots + ballMachineCount)` |
| ラリー長分布 | `totalRallies`, `within3Count`, `within5Count`, `sixToNineCount`, `tenPlusCount` | 試合: 1ポイントの総打数（自+相手）<br>フリー練習: トス区切りラリーの総打数（自+相手）<br>※試合勝率では `within3Count` (`1..3`) と `within5Count` (`1..5`) が累積、`sixToNineCount` (`6..9`) と `tenPlusCount` (`10+`) が非重複。フリー練習内訳 (`SessionDistributionSummary`) では `fourToFiveRallies` (`within5Count - within3Count`) により `1..3`, `4..5`, `6..9`, `10+` の排他 4 区分で合計 100% となる |

#### `PointWinStatsEmbedded` / `PointWinStats`（試合のみ）
`recordMatchPointOutcome` によりポイント決着時に更新される。`totalShotCount = max(pointLocalShots.size, pointLocalHitCount) + pointOpponentHitCount`、`receiverHitCount` はレシーブ側の接触回数。

| フィールド | 加算条件 |
| --- | --- |
| `serveTotalPoints` / `serveWonPoints` | `isLocalServe == true` / さらに `localWon == true` |
| `serveUnreturnedCount` | `isLocalServe && serverHitCount == 1 && localWon`（ノータッチエース＋レシーブミス含む） |
| `serveFaultCount` | `isLocalServe && receiverHitCount == 0 && !localWon`（ネット・オーバー・空振りフォルト） |
| `receiveTotalPoints` / `receiveWonPoints` | `isLocalServe == false` / さらに `localWon == true` |
| `receiveErrorCount` | `!isLocalServe && serverHitCount == 1 && !localWon`（ノータッチ＋レシーブミス） |
| `receiveOpponentFaultCount` | `!isLocalServe && receiverHitCount == 0 && localWon`（相手のサーブフォルト） |
| `within3Won`, `within5Won`, `sixToNineWon`, `tenPlusWon` | `localWon == true` かつ `totalShotCount` が各区間（`1..3`, `1..5`, `6..9`, `10+`）に該当 |

#### `ShotCategoryWinStatsEmbedded` / `ShotCategoryWinStats`（試合のみ）
ポイント決着時に、そのポイント内で打たれた分類済みショット（`pointLocalShots` / `pointOpponentShots`）を全件ループし、カテゴリごとの `(DecidedShots, WonShots)` を加算する（同じポイント内の全ショットがそのポイントの勝敗 `localWon` / `!localWon` を継承する）。

- 対象: `serve`, `rally`, `Wing` (3), `SpinType` (3), `ServeType` (9), `ServeSpinTier` (3), `StrokeTier` (6)

---

## 6. 集計・派生ロジックと UI 画面マッピング

### 6.1 相手 POV のゼロサム補数計算 (`MatchShotWinRateSummary.fromOpponentAggregates`)

相手視点のショット別勝率は `opp_shotWins` / `opp_stats` を直接使う一方、ポイント単位のメトリクスは DB カラムを重複保存せず、ローカル側の `pointWins` と `stats` からの補数で算出する。

| 相手 POV 指標 | 計算式 |
| --- | --- |
| 相手サーブ総数 / 勝数 | `oppServeTotal = local.receiveTotalPoints` / `oppServeWon = local.receiveTotalPoints - local.receiveWonPoints` |
| 相手サーブ Unreturned / Fault | `local.receiveErrorCount` / `local.receiveOpponentFaultCount` |
| 相手レシーブ総数 / 勝数 | `oppReceiveTotal = local.serveTotalPoints` / `oppReceiveWon = local.serveTotalPoints - local.serveWonPoints` |
| 相手レシーブミス / 被フォルト | `local.serveUnreturnedCount` / `local.serveFaultCount` |
| ラリー長別勝数 (`<=3`, `<=5`, `6-9`, `10+`) | `matchStats.<bucket>Count - localPointWins.<bucket>Won` |

> **全体勝率バッジ (`pointOverall`):** Match Win Rates の総合勝率バッジは、ロングラリーの打数による重み付けを避けるため、`pointOverall`（`(serve.wonShots + receive.wonShots) / (serve.decidedShots + receive.decidedShots)`）を表示する。

### 6.2 期間集計 (`PeriodCountStats`)

`free_practice_days` と `matches` を `UNION ALL`（iOS はメモリ上で合算）し、`DAY` / `WEEK` / `MONTH` / `YEAR` / `ALL` でグループ化する（ローカルプレイヤー視点のみ）。

- `matchCount`: `free_practice_days` は `0`、`matches` は `1` として `SUM`
- `activeDaysCount`: `COUNT(DISTINCT localDate)`
- `avgSpeedMps`: `SUM(sumRallySpeedMps) / SUM(totalRallyShots)`（加重平均）
- `maxSpeedMps`, `maxTopRevPerSec`, `maxBackRevPerSec`, `maxSideRevPerSec`: `MAX(...)`

### 6.3 UI 画面別データ対応表

| UI 画面 / コンポーネント | 主なデータソース | 表示項目 |
| --- | --- | --- |
| **Today タブ** (`TodayUiState` / `ETTCounterStore`) | • `observeStatsForDate(today)` → `PeriodCountStats`<br>• `observeFreePracticeDay(today)` → `FreePracticeSummaryRow`<br>• `observeMatchesForDate(today)` → `List<MatchSummaryRow>` | 本日の総ラリー打数・サーブ数・FH/MID/BH比率・スピン内訳・平均/最高速度・最大トップ/バック/サイド回転数、フリー練習カード、試合カード一覧（勝敗・セットスコア `localSetsWon-opponentSetsWon`・`roundScores`・ランク有無・相手ELO） |
| **History タブ** (`HistoryUiState` / `ETTCounterStore`) | • `PeriodCountStats` リスト（日/週/月/年）<br>• `observeMatchPeriodWinRates` → `MatchShotWinRateSummary`<br>• `DAY` 時: 選択日の `FreePracticeSummaryRow` & `List<MatchSummaryRow>`<br>• `WEEK/MONTH/YEAR` 時: 日別ブレークダウン `daysInSelectedPeriod` | 期間サマリー、積み上げ棒グラフ / 月間カレンダー（日別打球数）、**期間別マッチ勝率カード**（試合データのみ対象・練習は除外）、日別/アクティビティ別一覧 |
| **FreePracticeDetailView** | • `FreePracticeSummaryRow.distribution` (`SessionDistributionSummary`)<br>• `FreePracticeSummaryRow.stats` | 勝率（Win %）や相手視点は表示せず、4タブ（`Zone & Spin`, `Serve Types`, `Stroke Tiers`, `Rally Length`）で **構成比（Share %）と実数（`count/total`）**、および速度・回転ピークを表示 |
| **MatchDetailView** | • `MatchSummaryRow`（`stats` / `opponentStats`, `localWinRates` / `opponentWinRates`） | ヘッダー（勝敗・セットスコア・`roundScores`・日時・相手情報/利き手）＋ **`[ You | <Opponent> ]` POV 切替** ＋ 4タブ勝率ブレイクダウン（全体勝率・サーブ/レシーブ勝率・Unreturned/Fault/Receive Error・カテゴリ別 `wonShots/decidedShots`・ラリー長別勝率）＋ 速度・回転ピーク |
| **接続ステータス / バナー** | • `ServerConnectionState` (`Idle`, `HostNotConfigured`, `Unreachable`, `NoLogsFound`, `Syncing`, `Synced`) | 同期進捗（`fileIndex / totalFiles`）、未設定時の IP 入力案内、エラー診断 |
