//
//  ETTCounterTests.swift
//  ETTCounterTests
//
//  Created by Yuunan kin on 2026/11/30.
//

@testable import ETTCounter
import Foundation
import Testing

struct ETTCounterTests {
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
            #"[11/28/2026 11:42:08][71000,6700][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitFarSide"#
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
}
