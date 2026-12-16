//
//  ETTCounterTests.swift
//  ETTCounterTests
//
//  Created by Yuunan kin on 2026/11/30.
//

@testable import ETTCounter
import Foundation
import Testing

/// Unit test suite verifying point-outcome rules, log parsing, calendar bounds, and summary math.
struct ETTCounterTests {
    /// Verifies serve unreturned, serve fault, and receive error rules include touched-but-failed returns.
    @Test func unreturnedServeAndFailedReceiveIncludeTouchedMisses() async throws {
        var pw = PointWinStats()
        // 1. Untouched serve win (1 shot) -> serveUnreturnedCount +1
        pw = pw.withDecidedPoint(isLocalServe: true, localWon: true, totalShotCount: 1, receiverHitCount: 0)
        // 2. Touched & failed receive by opponent (2 shots) -> serveUnreturnedCount +1
        pw = pw.withDecidedPoint(isLocalServe: true, localWon: true, totalShotCount: 2, receiverHitCount: 1)
        // 3. 3rd-ball win (3 shots) -> NOT serveUnreturnedCount
        pw = pw.withDecidedPoint(isLocalServe: true, localWon: true, totalShotCount: 3, receiverHitCount: 1)
        // 4. Local serve fault -> serveFaultCount +1
        pw = pw.withDecidedPoint(isLocalServe: true, localWon: false, totalShotCount: 1, receiverHitCount: 0)
        // 5. Untouched receive loss (1 shot) -> receiveErrorCount +1
        pw = pw.withDecidedPoint(isLocalServe: false, localWon: false, totalShotCount: 1, receiverHitCount: 0)
        // 6. Touched & failed receive by local (2 shots) -> receiveErrorCount +1
        pw = pw.withDecidedPoint(isLocalServe: false, localWon: false, totalShotCount: 2, receiverHitCount: 1)
        // 7. 3rd-ball loss on receive (3 shots) -> NOT receiveErrorCount
        pw = pw.withDecidedPoint(isLocalServe: false, localWon: false, totalShotCount: 3, receiverHitCount: 1)
        // 8. Opponent serve fault -> receiveOpponentFaultCount +1
        pw = pw.withDecidedPoint(isLocalServe: false, localWon: true, totalShotCount: 1, receiverHitCount: 0)

        #expect(pw.serveTotalPoints == 4)
        #expect(pw.serveWonPoints == 3)
        #expect(pw.serveUnreturnedCount == 2)
        #expect(pw.serveFaultCount == 1)
        #expect(pw.receiveTotalPoints == 4)
        #expect(pw.receiveWonPoints == 1)
        #expect(pw.receiveErrorCount == 2)
        #expect(pw.receiveOpponentFaultCount == 1)
    }

    /// Verifies log parser classifies touched-and-failed receives as unreturned serves and receive errors.
    @Test func parserCountsTouchedAndFailedReceivesAsUnreturnedServeAndFailedReceive() async throws {
        let logLines = [
            #"[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}"#,
            #"[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)"#,
            #"[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}"#,
            // 1. Local serve untouched -> serveUnreturnedCount +1
            #"[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss"#,
            #"[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(0,0,0)"#,
            #"[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit"#,
            #"[11/28/2026 11:41:52][56500,5150][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit"#,
            // 2. Local serve touched & failed by opponent -> serveUnreturnedCount +1
            #"[11/28/2026 11:41:55][59000,5400][GameLogic]setting current state from PrePoint to PostToss"#,
            #"[11/28/2026 11:41:56][59500,5450][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(0,0,0)"#,
            #"[11/28/2026 11:41:56][59500,5450][GameLogic]setting current state from PostToss to PostServiceHit"#,
            #"[11/28/2026 11:41:56][59800,5480][GameLogic]setting current state from PostServiceHit to PostServiceBounce"#,
            #"[11/28/2026 11:41:57][60200,5520][MPMatch]Received ball hit from opponent: p:(0.10,0.95,1.50)  v:(0.0,-0.3,-8.0)  r:(0,0,0)"#,
            #"[11/28/2026 11:41:57][60200,5520][GameLogic]setting current state from PostServiceBounce to PostHit"#,
            #"[11/28/2026 11:41:58][61000,5600][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide"#,
            // 3. Opponent serve touched & mis-hit by local -> receiveErrorCount +1
            #"[11/28/2026 11:42:05][69000,6500][GameLogic]setting current state from PrePoint to PostToss"#,
            #"[11/28/2026 11:42:06][69500,6550][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-6.0)  r:(0,0,0)"#,
            #"[11/28/2026 11:42:06][69500,6550][GameLogic]setting current state from PostToss to PostServiceHit"#,
            #"[11/28/2026 11:42:06][69800,6580][GameLogic]setting current state from PostServiceHit to PostServiceBounce"#,
            #"[11/28/2026 11:42:07][70200,6620][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,-2.0,0.2)  r:(0,0,0)"#,
            #"[11/28/2026 11:42:08][71000,6700][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitFarSide"#,
        ]
        let parser = EttLogParser(
            fileName: "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs: 1_795_833_655_000,
            timeZone: TimeZone(secondsFromGMT: 0)!
        )
        for line in logLines {
            parser.processLine(line)
        }
        let out = parser.drainOutput()
        let m = try #require(out.matchUpdates.first)
        #expect(m.pointWinsDelta.serveTotalPoints == 2)
        #expect(m.pointWinsDelta.serveWonPoints == 2)
        #expect(m.pointWinsDelta.serveUnreturnedCount == 2)
        #expect(m.pointWinsDelta.receiveTotalPoints == 1)
        #expect(m.pointWinsDelta.receiveWonPoints == 0)
        #expect(m.pointWinsDelta.receiveErrorCount == 1)
    }

    /// Verifies calendar month generation spans inclusive year boundaries cleanly.
    @Test func buildCalendarMonthsProducesInclusiveRangeAcrossYearBoundary() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let start = cal.date(from: DateComponents(year: 2025, month: 11, day: 1))!
        let end = cal.date(from: DateComponents(year: 2026, month: 2, day: 1))!
        let months = ChartHelpers.buildCalendarMonths(minMonthStart: start, maxMonthStart: end, calendar: cal)
        #expect(months.count == 4)
        let ym = months.map { cal.dateComponents([.year, .month], from: $0) }
        #expect(ym.map(\.year) == [2025, 2025, 2026, 2026])
        #expect(ym.map(\.month) == [11, 12, 1, 2])
    }

    /// Verifies percentage normalization, rate formatting, and point-overall summary aggregation.
    @Test func normalizedPercentagesAndPointOverallMatchSpec() {
        #expect(computeNormalizedPercentages([1, 1, 1]) == [34, 33, 33])
        #expect(computeNormalizedPercentages([0, 0, 0]) == [0, 0, 0])
        #expect(formatRatePctText(numerator: 0, denominator: 0, pct: 0) == "—")
        #expect(formatRatePctText(numerator: 0, denominator: 10, pct: 0) == "0%")
        #expect(formatRatePctText(numerator: 1, denominator: 500, pct: 0.2) == "<1%")
        #expect(formatRatePctText(numerator: 3, denominator: 500, pct: 0.6) == "1%")

        var stats = SessionStats()
        stats.totalRallyShots = 34
        stats.serveCount = 10
        stats.totalRallies = 18
        stats.within3Count = 9
        stats.within5Count = 12
        stats.sixToNineCount = 3
        stats.tenPlusCount = 3

        let dist = SessionDistributionSummary.fromStats(stats)
        #expect(dist.fourToFiveRallies.count == 3)
        #expect(dist.sixToNineRallies.count == 3)

        var pw = PointWinStats()
        pw.serveTotalPoints = 8
        pw.serveWonPoints = 6
        pw.receiveTotalPoints = 10
        pw.receiveWonPoints = 4
        var sw = ShotCategoryWinStats()
        sw.serveDecidedShots = 8
        sw.serveWonShots = 6
        sw.rallyDecidedShots = 32
        sw.rallyWonShots = 18
        let summary = MatchShotWinRateSummary.fromAggregates(stats: stats, pointWins: pw, shotWins: sw)
        #expect(summary.overall.wonShots == 24)
        #expect(summary.pointOverall.decidedShots == 18)
        #expect(summary.pointOverall.wonShots == 10)
    }

    /// Verifies speculative held Local Responses roll back on point continuation and vertical ball spawners are ignored.
    @Test func parserRollsBackSpeculativeLocalResponseAndExcludesVerticalSpawner() throws {
        let logLines = [
            #"[12/01/2026 16:07:05][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}"#,
            #"[12/01/2026 16:07:06][4000,150][RoomPosition]calling MoveUserIntoPosition(TableSideA)"#,
            #"[12/01/2026 16:07:10][5000,200][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"79019999","Ranked":"True","Winner":"-1","HomeUserId":"304879","AwayUserId":"999999","Players":[{"Id":"1","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"2","userId":"999999","userName":"opp","CurrentELO":"2200","Team":"1"}],"Rounds":[]}]}"#,
            #"[12/01/2026 16:07:11][5500,220][MPMatch]Sending ball hit to opponent: p:(0.30,0.95,-1.50)  v:(0.0,1.2,8.0)  r:(4000,0,0)"#,
            #"[12/01/2026 16:07:15][8000,400][GameLogic]setting current state from PrePoint to PostToss"#,
            #"[12/01/2026 16:07:16][8500,450][MPMatch]Received ball hit from opponent: pos:(0.00,1.25,1.55) vel:(0.00,-1.40,0.00) rrate:(0,0,0)"#,
            #"[12/01/2026 16:07:17][9000,500][MPMatch]Sending ball hit to opponent: p:(0.25,1.10,-1.90)  v:(0.0,-0.4,5.5)  r:(-14400,3600,0)"#,
            #"[12/01/2026 16:07:17][9000,500][GameLogic]setting current state from PostToss to PostServiceHit"#,
            #"[12/01/2026 16:07:17][9200,520][GameLogic]setting current state from PostServiceHit to PostServiceBounce"#,
            #"[12/01/2026 16:07:18][9500,550][GameLogic]Changing [gameLogicHeld] from [False] to [True] (changeIndex:7)"#,
            #"[12/01/2026 16:07:18][9510,551][GameLogic]Local Response:PongGameResponse_SenderWin_OpponentDidNotHit"#,
            #"[12/01/2026 16:07:18][9600,560][GameLogic]Changing [gameLogicHeld] from [True] to [False] (changeIndex:8)"#,
            #"[12/01/2026 16:07:18][9610,561][MPMatch]Received ball hit from opponent: pos:(0.10,0.95,1.50) vel:(0.0,1.2,-9.0) rrate:(0,0,0)"#,
            #"[12/01/2026 16:07:19][9620,562][GameLogic]setting current state from PostServiceBounce to PostBounce"#,
            #"[12/01/2026 16:07:19][10100,610][GameLogic]Local Response:PongGameResponse_SenderWin_OpponentDidNotHit"#,
            #"[12/01/2026 16:07:19][10110,611][GameLogic]Changing [pointRunning] from [True] to [False] (changeIndex:9)"#,
        ]
        let parser = EttLogParser(
            fileName: "ALL-12.01.2026.4.07.05.PM.log",
            fileStartTimeMs: 1_796_096_825_000,
            timeZone: TimeZone(secondsFromGMT: 0)!
        )
        for line in logLines {
            parser.processLine(line)
        }
        let out = parser.drainOutput()
        let m = try #require(out.matchUpdates.first)
        #expect(m.statsDelta.serveCount == 1)
        #expect(m.statsDelta.totalRallyShots == 0)
        #expect(m.statsDelta.maxBackRevPerSec > 39.5 && m.statsDelta.maxBackRevPerSec < 40.5)
        #expect(m.statsDelta.maxSideRevPerSec > 9.5 && m.statsDelta.maxSideRevPerSec < 10.5)
        #expect(m.pointWinsDelta.serveTotalPoints == 1)
        #expect(m.pointWinsDelta.serveWonPoints == 0)
        #expect(m.opponentStatsDelta.totalRallyShots == 1)
    }

    /// Verifies custom-room matches and remote-only rallies between other players are ignored.
    @Test func parserIgnoresThirdPartyCustomRoomMatchesAndRemoteOnlyRallies() async throws {
        let logLines = [
            #"[12/05/2026 21:57:54][7012,251][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}"#,
            #"[12/05/2026 21:58:45][58654,6314][RoomPosition]calling MoveUserIntoPosition(TableSideA)"#,
            // Two remote players rally in free practice without local participation -> ignored for rallies and streak
            #"[12/05/2026 22:55:00][3433165,410558][MPMatch]Received ball toss from opponent: pos:(0.30,1.07,-1.47) vel:(0.01,2.40,-0.83)"#,
            #"[12/05/2026 22:55:00][3433673,410619][MPMatch]Received ball hit from opponent: pos:(0.30,1.02,-1.87) vel:(-0.55,-1.07,5.71) rrate:(0,0,0)"#,
            #"[12/05/2026 22:55:01][3434590,410729][MPMatch]Received ball hit from opponent: pos:(0.17,0.93,1.27) vel:(0.20,0.71,-4.44) rrate:(0,0,0)"#,
            #"[12/05/2026 22:55:02][3435000,410780][MPMatch]Received ball hit from opponent: pos:(-0.20,0.95,-1.40) vel:(0.30,1.20,6.10) rrate:(0,0,0)"#,
            // Local player participates in a 2-shot free-practice rally -> counts as 1 rally and bestRallyStreak = 2
            #"[12/05/2026 23:00:00][3700000,450000][MPMatch]Sending ball toss to opponent: p:(0.11,1.31,-1.67)  v:(0.48,1.84,-0.50)"#,
            #"[12/05/2026 23:00:01][3700500,450060][MPMatch]Sending ball hit to opponent: p:(0.26,1.15,-1.92)  v:(-0.25,-0.53,4.81)  r:(11780,402,981)"#,
            #"[12/05/2026 23:00:02][3701500,450180][MPMatch]Received ball hit from opponent: pos:(0.10,1.00,1.50) vel:(0.00,1.20,-6.00) rrate:(0,0,0)"#,
            // Two other players (Kaiha vs snsn) play a match while local player spectates -> ignored
            #"    FullSnapshot reads {"PlayerIds":[1745,140923],"PlayerELOs":[2704,2371],"PlayerNames":["Kaiha","snsn"],"RoundScores":[],"MatchId":"79091546"}"#,
            #"[12/05/2026 23:07:07][4160109,497648][RoomPosition]calling MoveUserIntoPosition(Spectator)"#,
            #"[12/05/2026 23:07:07][4160161,497652][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"79091546","Ranked":"False","Winner":"-1","HomeUserId":"1745","AwayUserId":"140923","Players":[{"Id":"158183067","userId":"1745","userName":"Kaiha","CurrentELO":"2704","Team":"0"},{"Id":"158183068","userId":"140923","userName":"snsn","CurrentELO":"2371","Team":"1"}],"Rounds":[]}]}"#,
            #"[12/05/2026 23:07:20][4173000,499100][GameLogic]setting current state from PrePoint to PostToss"#,
            #"[12/05/2026 23:07:21][4173500,499160][MPMatch]Received ball toss from opponent: pos:(-0.20,1.30,-1.40) vel:(0.10,2.20,0.20) rrate:(0,0,0)"#,
            #"[12/05/2026 23:07:22][4174000,499220][MPMatch]Received ball hit from opponent: pos:(-0.30,1.01,-1.87) vel:(1.20,-0.80,6.10) rrate:(0,0,0)"#,
            #"[12/05/2026 23:07:23][4175000,499340][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide"#,
            #"Snapshot reads: {"PlayerIds":[1745,140923],"PlayerNames":["Kaiha","snsn"],"RoundScores":[[6,11],[12,10],[10,12]],"MatchId":"79091546","MatchWinner":"140923"}"#,
            #"[12/05/2026 23:14:32][4605232,551008][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"79091546","Ranked":"False","Winner":"1","HomeUserId":"1745","AwayUserId":"140923","Players":[{"Id":"158183067","userId":"1745","userName":"Kaiha","CurrentELO":"2704","Team":"0"},{"Id":"158183068","userId":"140923","userName":"snsn","CurrentELO":"2371","Team":"1"}],"Rounds":[{"Id":"1","RoundNumber":"0","HomeScore":"6","AwayScore":"11"},{"Id":"2","RoundNumber":"0","HomeScore":"12","AwayScore":"10"},{"Id":"3","RoundNumber":"0","HomeScore":"10","AwayScore":"11"}]}]}"#,
            #"[12/05/2026 23:14:32][4605324,551012][RoomPosition]calling MoveUserIntoPosition(TableSideA)"#,
            #"[12/06/2026 00:16:04][Info]Closed file at 12/06/2026 00:16:04"#,
        ]

        let parser = EttLogParser(
            fileName: "ALL-12.05.2026.9.57.46.PM.log",
            fileStartTimeMs: 1_796_475_466_000,
            timeZone: TimeZone(secondsFromGMT: 0)!
        )
        for line in logLines {
            parser.processLine(line)
        }
        let out = parser.drainOutput()

        #expect(out.matchUpdates.isEmpty)
        #expect(out.activeMatchId == nil)
        #expect(out.currentOpponent == nil)
        #expect(out.newlyIngestedShotCount == 1)
        #expect(out.bestRallyStreak == 2)
        let fp = try #require(out.freePracticeDeltas.first?.stats)
        #expect(fp.serveCount == 1)
        #expect(fp.totalRallyShots == 0)
        #expect(fp.totalRallies == 1)
        #expect(fp.within3Count == 1)
    }

    /// Verifies matches with zero completed sets are marked invalid across persisted and summary models.
    @Test func zeroSetMatchesReportIsInvalid() {
        func makeRecord(matchId: String, isWinner: Bool?, localSets: Int, oppSets: Int) -> MatchRecord {
            MatchRecord(
                matchId: matchId,
                localDate: "2026-12-08",
                localWeek: "2026-W50",
                localMonth: "2026-12",
                opponentName: "Opp",
                opponentElo: nil,
                opponentHand: nil,
                isRanked: true,
                isWinner: isWinner,
                localSetsWon: localSets,
                opponentSetsWon: oppSets,
                roundScores: nil,
                startedAtMs: 1000,
                endedAtMs: 2000,
                stats: SessionStats(),
                pointWins: PointWinStats(),
                shotWins: ShotCategoryWinStats(),
                opponentStats: SessionStats(),
                opponentShotWins: ShotCategoryWinStats()
            )
        }

        let zeroSet = makeRecord(matchId: "m-invalid-0", isWinner: nil, localSets: 0, oppSets: 0)
        let zeroSetWinner = makeRecord(matchId: "m-invalid-win", isWinner: true, localSets: 0, oppSets: 0)
        let validOneSet = makeRecord(matchId: "m-valid-1", isWinner: true, localSets: 1, oppSets: 0)

        #expect(zeroSet.isInvalid)
        #expect(zeroSet.toSummaryRow().isInvalid)
        #expect(zeroSetWinner.isInvalid)
        #expect(zeroSetWinner.toSummaryRow().isInvalid)
        #expect(!validOneSet.isInvalid)
        #expect(!validOneSet.toSummaryRow().isInvalid)
    }

    /// Verifies LAN subnet candidate filtering, clamping, priority host placement, and ETT JSON validation.
    @Test func lanSubnetCalculatorAndFingerprintValidation() async {
        let interfaces = [
            LanInterfaceAddress(interfaceName: "pdp_ip0", ipHostOrder: 0x0A14_1E28, prefixLength: 24),
            LanInterfaceAddress(interfaceName: "utun0", ipHostOrder: 0x0A08_0002, prefixLength: 24),
            LanInterfaceAddress(interfaceName: "en0", ipHostOrder: 0xC0A8_010A, prefixLength: 24),
            LanInterfaceAddress(interfaceName: "bridge0", ipHostOrder: 0xAC10_2A07, prefixLength: 16),
        ]

        let candidates = LanSubnetCalculator.buildCandidateIps(
            interfaces: interfaces,
            priorityHost: "192.168.1.45"
        )

        #expect(candidates.first == "192.168.1.45")
        #expect(!candidates.contains("192.168.1.10"))
        #expect(!candidates.contains("192.168.1.0"))
        #expect(!candidates.contains("192.168.1.255"))
        #expect(!candidates.contains(where: { $0.hasPrefix("10.20.30.") }))
        #expect(!candidates.contains(where: { $0.hasPrefix("10.8.0.") }))
        #expect(candidates.contains("172.16.42.1"))
        #expect(candidates.count == 253 + 253)

        let validPayload = Data(#"{"output":[]}"#.utf8)
        let invalidPayload = Data(#"{"hello":"world"}"#.utf8)
        #expect(LanSubnetCalculator.isEttListingPayload(validPayload))
        #expect(!LanSubnetCalculator.isEttListingPayload(invalidPayload))

        let scanner = QuestLanScanner(interfacesProvider: { [] })
        let noWifi = await scanner.discoverQuest()
        #expect(noWifi == .noWifiNetwork)
    }

    /// Verifies solo and custom-room ball machine returns are counted individually, added to totalShots, and excluded from serves/rallies.
    @Test func ballMachineReturnsCountedIndividuallyAndFiltered() throws {
        let logLines = [
            "[12/13/2026 16:41:59][5157,139][Trackables-Info]OnEnable Trackable Prefab:MirrorPongManager(Clone)",
            "[12/13/2026 16:41:59][5186,139][RoomPosition]calling MoveUserIntoPosition(TableSideA)",
            "[12/13/2026 16:42:26][31956,3070][Info]GAME STATE PREV Home CURRENT ballMachine",
            "[12/13/2026 16:42:26][32037,3076][Trackables-Info]OnEnable Trackable Prefab:BallLauncherMesh",
            "[12/13/2026 16:43:35][101619,11384][MPMatch]Sending ball toss to opponent: p:(0.977,0.980,2.475)  v:(-5.901,2.400,-16.490)",
            "[12/13/2026 16:43:38][104131,11685][MPMatch]Sending ball hit to opponent: p:(-0.374,0.978,-1.695)  v:(3.178,1.625,9.422)  r:(24007.9,13790.0,-7790.9)",
            "[12/13/2026 17:29:55][Info]Closed file at 12/13/2026 17:29:55",
        ]

        let parser = EttLogParser(
            fileName: "ALL-12.13.2026.4.41.54.PM.log",
            fileStartTimeMs: 1_797_147_714_000,
            timeZone: TimeZone(secondsFromGMT: 0)!
        )
        for line in logLines {
            parser.processLine(line)
        }
        let out = parser.drainOutput()

        #expect(out.newlyIngestedShotCount == 1)
        let fp = try #require(out.freePracticeDeltas.first?.stats)
        #expect(fp.serveCount == 0)
        #expect(fp.totalRallyShots == 0)
        #expect(fp.totalRallies == 0)
        #expect(fp.ballMachineCount == 1)
        #expect(fp.totalShots == 1)
    }

    /// Verifies legacy SessionStats JSON without `ballMachineCount` decodes cleanly with default zero.
    @Test func legacySessionStatsDecodesWithoutBallMachineCount() throws {
        let legacyJson = Data(#"{"totalRallyShots":5,"serveCount":2}"#.utf8)
        let decoded = try JSONDecoder().decode(SessionStats.self, from: legacyJson)
        #expect(decoded.totalRallyShots == 5)
        #expect(decoded.serveCount == 2)
        #expect(decoded.ballMachineCount == 0)
        #expect(decoded.totalShots == 7)
    }

    /// Verifies Echo Mode (`echoMachine` / `EchoMachineBall`) returns count in `ballMachineCount`, reject backward mishits,
    /// and clear Echo Mode state cleanly when transitioning out to normal warmup/match play.
    @Test func echoModeReturnsCountedInMachineCategoryAndResetOnExit() throws {
        let logLines = [
            "[12/16/2026 17:55:51][109,0][Info]Loading Settings JSON for object:ElevenSettings {\"paddleHand\":\"Right\"}",
            "[12/16/2026 17:56:57][66618,7018][Info]GAME STATE PREV Home CURRENT echoMachine",
            "[12/16/2026 17:56:57][66869,7025][RoomPosition]calling MoveUserIntoPosition(TableSideA)",
            "[12/16/2026 17:57:03][72703,7715][Physics-Info]Running collectListeners for EchoMachineBall",
            "[12/16/2026 17:57:08][77897,8335][Physics-BallCollisions]..postCollisionState:{pos:(-0.283,1.044,-1.155),vel:(2.418,1.630,12.244),rRate:(14426.409,2341.586,-4151.224)}",
            "[12/16/2026 17:57:18][87840,9528][Physics-BallCollisions]..postCollisionState:{pos:(0.669,1.094,-1.129),vel:(-4.190,0.774,10.001),rRate:(27473.932,-3689.537,11875.934)}",
            "[12/16/2026 17:57:22][91000,9900][Physics-BallCollisions]..postCollisionState:{pos:(0.554,1.010,-1.490),vel:(2.540,3.167,-2.128),rRate:(4000.0,1000.0,500.0)}",
            "[12/16/2026 17:57:40][109576,12133][Physics-Info]Actually destroying the fun ball component for game object: EchoMachineBall",
            "[12/16/2026 18:25:23][1772204,210898][Info]GAME STATE PREV echoMachine CURRENT QuickMatchWarmup",
            "[12/16/2026 18:25:25][1774000,211100][MPMatch]Sending ball toss to opponent: p:(0.122,1.316,-1.564)  v:(0.304,2.090,-0.771)",
            "[12/16/2026 18:25:26][1774500,211160][MPMatch]Sending ball hit to opponent: p:(0.265,1.156,-1.926)  v:(-0.253,-0.530,4.819)  r:(11780.2,402.2,981.7)",
            "[12/16/2026 18:25:30][Info]Closed file at 12/16/2026 18:25:30",
        ]

        let parser = EttLogParser(
            fileName: "ALL-12.16.2026.5.55.50.PM.log",
            fileStartTimeMs: 1_797_411_350_000,
            timeZone: TimeZone(secondsFromGMT: 0)!
        )
        for line in logLines {
            parser.processLine(line)
        }
        let out = parser.drainOutput()

        #expect(out.newlyIngestedShotCount == 3)
        let fp = try #require(out.freePracticeDeltas.first?.stats)
        #expect(fp.ballMachineCount == 2)
        #expect(fp.serveCount == 1)
        #expect(fp.totalRallyShots == 0)
        #expect(fp.totalRallies == 1)
        #expect(fp.totalShots == 3)
        #expect(fp.forehandCount == 1)
        #expect(fp.backhandCount == 1)
    }
}
