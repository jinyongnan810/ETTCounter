package com.ettcounter.common.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ettcounter.common.model.DoublesPlayerRole
import com.ettcounter.common.model.ServeSpinTier
import com.ettcounter.common.model.ServeType
import com.ettcounter.common.model.SpinType
import com.ettcounter.common.model.StrokeTier
import com.ettcounter.common.model.Wing
import com.ettcounter.common.parser.ClassifiedShot
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

// Room entity tracking ingestion byte offsets and parser watermarks for each log file.
@Entity(tableName = "ingested_files")
data class IngestedFileEntity(
    // Log file name serving as the unique primary key.
    @PrimaryKey val fileName: String,
    // File start timestamp parsed from the file name in epoch milliseconds.
    val fileStartTimeMs: Long,
    // Total byte offset consumed so far from the log file.
    val lastByteOffset: Long,
    // Wall-clock timestamp in milliseconds of the last processed log line.
    val lastWallTimeMs: Long,
    // In-game elapsed milliseconds of the last processed log line.
    val lastElapsedMs: Long,
    // Frame index of the last processed log line.
    val lastFrame: Long,
    // Last detected dominant hand name recorded while reading this file.
    val lastPaddleHand: String?,
    // Last detected table side name recorded while reading this file.
    val lastTableSide: String?,
    // True once the file is no longer active or its closing log line was seen.
    val isFinalized: Boolean,
    // Epoch millisecond timestamp when this watermark record was last saved.
    val updatedAtMs: Long,
    // Last local player account ID observed while reading this or earlier files.
    val lastLocalPlayerId: String? = null,
    // Last local player username observed while reading this or earlier files.
    val lastLocalPlayerName: String? = null,
    // Active multiplayer match ID at the end of this log file batch, if any.
    val activeMatchId: String? = null,
    // Active multiplayer opponent display name at the end of this batch, if any.
    val activeOpponent: String? = null,
    // Active multiplayer opponent ELO string at the end of this batch, if known.
    val activeOpponentElo: String? = null,
    // Active multiplayer opponent dominant hand (RIGHT/LEFT) at the end of this batch, if known.
    val activeOpponentHand: String? = null
)

// Shared pre-aggregated shot, speed, spin, category, and rally-length metrics stored as native SQLite columns.
data class SessionStatsEmbedded(
    val totalRallyShots: Int = 0,
    val serveCount: Int = 0,
    val ballMachineCount: Int = 0,
    val forehandCount: Int = 0,
    val middleCount: Int = 0,
    val backhandCount: Int = 0,
    val topspinCount: Int = 0,
    val chopCount: Int = 0,
    val flatCount: Int = 0,
    val sumRallySpeedMps: Double = 0.0,
    val maxSpeedMps: Float = 0f,
    val maxTopRevPerSec: Float = 0f,
    val maxBackRevPerSec: Float = 0f,
    val maxSideRevPerSec: Float = 0f,
    // 9 ServeType counters
    val pendulumTopspinCount: Int = 0,
    val pendulumSidespinCount: Int = 0,
    val pendulumBackspinCount: Int = 0,
    val revPendulumTopspinCount: Int = 0,
    val revPendulumSidespinCount: Int = 0,
    val revPendulumBackspinCount: Int = 0,
    val straightTopspinServeCount: Int = 0,
    val straightBackspinServeCount: Int = 0,
    val flatServeCount: Int = 0,
    // 3 ServeSpinTier counters
    val serveHeavyCount: Int = 0,
    val serveLightCount: Int = 0,
    val serveFlatTierCount: Int = 0,
    // 6 StrokeTier counters (rally only)
    val heavyLoopCount: Int = 0,
    val lightTopspinCount: Int = 0,
    val fastDriveCount: Int = 0,
    val flatBlockCount: Int = 0,
    val pushLightChopCount: Int = 0,
    val heavyChopCount: Int = 0,
    // Rally length distribution (cumulative within3 / within5, exclusive 6..9 / 10+)
    val totalRallies: Int = 0,
    val within3Count: Int = 0,
    val within5Count: Int = 0,
    val sixToNineCount: Int = 0,
    val tenPlusCount: Int = 0
) {
    // Total strokes (serves + rally shots + ball machine returns) recorded.
    @get:Ignore
    val totalShots: Int
        get() = serveCount + totalRallyShots + ballMachineCount

    // Total non-serve strokes (rally shots + ball machine returns) used as breakdown/speed denominator.
    @get:Ignore
    val nonServeShotCount: Int
        get() = totalRallyShots + ballMachineCount

    // Weighted mean non-serve shot speed in m/s derived from accumulated speed sum and non-serve shot count.
    @get:Ignore
    val avgSpeedMps: Float
        get() = if (nonServeShotCount > 0) (sumRallySpeedMps / nonServeShotCount).toFloat() else 0f

    // True when at least one rally shot, serve, or ball machine return was recorded.
    @get:Ignore
    val hasShots: Boolean
        get() = totalRallyShots > 0 || serveCount > 0 || ballMachineCount > 0

    // True when any shot, serve, ball machine return, or rally length count is non-zero.
    @get:Ignore
    val isNonZero: Boolean
        get() = totalRallyShots > 0 || serveCount > 0 || ballMachineCount > 0 || totalRallies > 0

    // Adds delta counts and updates peak speed/spin maxima.
    fun mergeWith(delta: SessionStatsEmbedded): SessionStatsEmbedded = SessionStatsEmbedded(
        totalRallyShots = totalRallyShots + delta.totalRallyShots,
        serveCount = serveCount + delta.serveCount,
        ballMachineCount = ballMachineCount + delta.ballMachineCount,
        forehandCount = forehandCount + delta.forehandCount,
        middleCount = middleCount + delta.middleCount,
        backhandCount = backhandCount + delta.backhandCount,
        topspinCount = topspinCount + delta.topspinCount,
        chopCount = chopCount + delta.chopCount,
        flatCount = flatCount + delta.flatCount,
        sumRallySpeedMps = sumRallySpeedMps + delta.sumRallySpeedMps,
        maxSpeedMps = maxOf(maxSpeedMps, delta.maxSpeedMps),
        maxTopRevPerSec = maxOf(maxTopRevPerSec, delta.maxTopRevPerSec),
        maxBackRevPerSec = maxOf(maxBackRevPerSec, delta.maxBackRevPerSec),
        maxSideRevPerSec = maxOf(maxSideRevPerSec, delta.maxSideRevPerSec),
        pendulumTopspinCount = pendulumTopspinCount + delta.pendulumTopspinCount,
        pendulumSidespinCount = pendulumSidespinCount + delta.pendulumSidespinCount,
        pendulumBackspinCount = pendulumBackspinCount + delta.pendulumBackspinCount,
        revPendulumTopspinCount = revPendulumTopspinCount + delta.revPendulumTopspinCount,
        revPendulumSidespinCount = revPendulumSidespinCount + delta.revPendulumSidespinCount,
        revPendulumBackspinCount = revPendulumBackspinCount + delta.revPendulumBackspinCount,
        straightTopspinServeCount = straightTopspinServeCount + delta.straightTopspinServeCount,
        straightBackspinServeCount = straightBackspinServeCount + delta.straightBackspinServeCount,
        flatServeCount = flatServeCount + delta.flatServeCount,
        serveHeavyCount = serveHeavyCount + delta.serveHeavyCount,
        serveLightCount = serveLightCount + delta.serveLightCount,
        serveFlatTierCount = serveFlatTierCount + delta.serveFlatTierCount,
        heavyLoopCount = heavyLoopCount + delta.heavyLoopCount,
        lightTopspinCount = lightTopspinCount + delta.lightTopspinCount,
        fastDriveCount = fastDriveCount + delta.fastDriveCount,
        flatBlockCount = flatBlockCount + delta.flatBlockCount,
        pushLightChopCount = pushLightChopCount + delta.pushLightChopCount,
        heavyChopCount = heavyChopCount + delta.heavyChopCount,
        totalRallies = totalRallies + delta.totalRallies,
        within3Count = within3Count + delta.within3Count,
        within5Count = within5Count + delta.within5Count,
        sixToNineCount = sixToNineCount + delta.sixToNineCount,
        tenPlusCount = tenPlusCount + delta.tenPlusCount
    )

    // Accumulates a single classified shot into serve or rally metrics.
    fun withShot(shot: ClassifiedShot): SessionStatsEmbedded {
        val topPeak = if (shot.topRevPerSec > 0f) shot.topRevPerSec else 0f
        val backPeak = if (shot.topRevPerSec < 0f) -shot.topRevPerSec else 0f
        val sidePeak = abs(shot.sideRevPerSec)
        if (shot.isServe) {
            val st = shot.serveType
            val tier = shot.serveSpinTier
            return copy(
                serveCount = serveCount + 1,
                maxTopRevPerSec = maxOf(maxTopRevPerSec, topPeak),
                maxBackRevPerSec = maxOf(maxBackRevPerSec, backPeak),
                maxSideRevPerSec = maxOf(maxSideRevPerSec, sidePeak),
                pendulumTopspinCount = pendulumTopspinCount + if (st == ServeType.PENDULUM_TOPSPIN) 1 else 0,
                pendulumSidespinCount = pendulumSidespinCount + if (st == ServeType.PENDULUM_SIDESPIN) 1 else 0,
                pendulumBackspinCount = pendulumBackspinCount + if (st == ServeType.PENDULUM_BACKSPIN) 1 else 0,
                revPendulumTopspinCount = revPendulumTopspinCount + if (st == ServeType.REV_PENDULUM_TOPSPIN) 1 else 0,
                revPendulumSidespinCount = revPendulumSidespinCount + if (st == ServeType.REV_PENDULUM_SIDESPIN) 1 else 0,
                revPendulumBackspinCount = revPendulumBackspinCount + if (st == ServeType.REV_PENDULUM_BACKSPIN) 1 else 0,
                straightTopspinServeCount = straightTopspinServeCount + if (st == ServeType.TOPSPIN) 1 else 0,
                straightBackspinServeCount = straightBackspinServeCount + if (st == ServeType.BACKSPIN) 1 else 0,
                flatServeCount = flatServeCount + if (st == ServeType.FLAT) 1 else 0,
                serveHeavyCount = serveHeavyCount + if (tier == ServeSpinTier.HEAVY) 1 else 0,
                serveLightCount = serveLightCount + if (tier == ServeSpinTier.LIGHT) 1 else 0,
                serveFlatTierCount = serveFlatTierCount + if (tier == ServeSpinTier.FLAT) 1 else 0
            )
        }
        return copy(
            totalRallyShots = totalRallyShots + if (shot.isBallMachine) 0 else 1,
            ballMachineCount = ballMachineCount + if (shot.isBallMachine) 1 else 0,
            forehandCount = forehandCount + if (shot.wing == Wing.FOREHAND) 1 else 0,
            middleCount = middleCount + if (shot.wing == Wing.MIDDLE) 1 else 0,
            backhandCount = backhandCount + if (shot.wing == Wing.BACKHAND) 1 else 0,
            topspinCount = topspinCount + if (shot.spinType == SpinType.TOPSPIN) 1 else 0,
            chopCount = chopCount + if (shot.spinType == SpinType.CHOP) 1 else 0,
            flatCount = flatCount + if (shot.spinType == SpinType.FLAT) 1 else 0,
            sumRallySpeedMps = sumRallySpeedMps + shot.speedMps.toDouble(),
            maxSpeedMps = maxOf(maxSpeedMps, shot.speedMps),
            maxTopRevPerSec = maxOf(maxTopRevPerSec, topPeak),
            maxBackRevPerSec = maxOf(maxBackRevPerSec, backPeak),
            maxSideRevPerSec = maxOf(maxSideRevPerSec, sidePeak),
            heavyLoopCount = heavyLoopCount + if (shot.strokeTier == StrokeTier.HEAVY_LOOP) 1 else 0,
            lightTopspinCount = lightTopspinCount + if (shot.strokeTier == StrokeTier.LIGHT_TOPSPIN) 1 else 0,
            fastDriveCount = fastDriveCount + if (shot.strokeTier == StrokeTier.FAST_DRIVE) 1 else 0,
            flatBlockCount = flatBlockCount + if (shot.strokeTier == StrokeTier.FLAT_BLOCK) 1 else 0,
            pushLightChopCount = pushLightChopCount + if (shot.strokeTier == StrokeTier.PUSH_LIGHT_CHOP) 1 else 0,
            heavyChopCount = heavyChopCount + if (shot.strokeTier == StrokeTier.HEAVY_CHOP) 1 else 0
        )
    }

    // Increments totalRallies and matching rally-length buckets for a closed rally with totalShots contacts.
    fun withRallyLength(totalShots: Int): SessionStatsEmbedded {
        if (totalShots <= 0) return this
        return copy(
            totalRallies = totalRallies + 1,
            within3Count = within3Count + if (totalShots <= 3) 1 else 0,
            within5Count = within5Count + if (totalShots <= 5) 1 else 0,
            sixToNineCount = sixToNineCount + if (totalShots in 6..9) 1 else 0,
            tenPlusCount = tenPlusCount + if (totalShots >= 10) 1 else 0
        )
    }
}

// Point-level serve, receive, fault, and rally-length win counts for a multiplayer match.
data class PointWinStatsEmbedded(
    val serveTotalPoints: Int = 0,
    val serveWonPoints: Int = 0,
    val serveUnreturnedCount: Int = 0,
    val serveFaultCount: Int = 0,
    val receiveTotalPoints: Int = 0,
    val receiveWonPoints: Int = 0,
    val receiveErrorCount: Int = 0,
    val receiveOpponentFaultCount: Int = 0,
    val within3Won: Int = 0,
    val within5Won: Int = 0,
    val sixToNineWon: Int = 0,
    val tenPlusWon: Int = 0
) {
    // Sums two PointWinStatsEmbedded instances field by field.
    fun mergeWith(delta: PointWinStatsEmbedded): PointWinStatsEmbedded = PointWinStatsEmbedded(
        serveTotalPoints = serveTotalPoints + delta.serveTotalPoints,
        serveWonPoints = serveWonPoints + delta.serveWonPoints,
        serveUnreturnedCount = serveUnreturnedCount + delta.serveUnreturnedCount,
        serveFaultCount = serveFaultCount + delta.serveFaultCount,
        receiveTotalPoints = receiveTotalPoints + delta.receiveTotalPoints,
        receiveWonPoints = receiveWonPoints + delta.receiveWonPoints,
        receiveErrorCount = receiveErrorCount + delta.receiveErrorCount,
        receiveOpponentFaultCount = receiveOpponentFaultCount + delta.receiveOpponentFaultCount,
        within3Won = within3Won + delta.within3Won,
        within5Won = within5Won + delta.within5Won,
        sixToNineWon = sixToNineWon + delta.sixToNineWon,
        tenPlusWon = tenPlusWon + delta.tenPlusWon
    )

    // Records a single decided multiplayer point outcome.
    fun withDecidedPoint(
        isLocalServe: Boolean,
        localWon: Boolean,
        totalShotCount: Int,
        receiverHitCount: Int = if (totalShotCount <= 1) 0 else 1
    ): PointWinStatsEmbedded {
        val serverHitCount = totalShotCount - receiverHitCount
        return PointWinStatsEmbedded(
            serveTotalPoints = serveTotalPoints + if (isLocalServe) 1 else 0,
            serveWonPoints = serveWonPoints + if (isLocalServe && localWon) 1 else 0,
            serveUnreturnedCount = serveUnreturnedCount + if (isLocalServe && serverHitCount == 1 && localWon) 1 else 0,
            serveFaultCount = serveFaultCount + if (isLocalServe && receiverHitCount == 0 && !localWon) 1 else 0,
            receiveTotalPoints = receiveTotalPoints + if (!isLocalServe) 1 else 0,
            receiveWonPoints = receiveWonPoints + if (!isLocalServe && localWon) 1 else 0,
            receiveErrorCount = receiveErrorCount + if (!isLocalServe && serverHitCount == 1 && !localWon) 1 else 0,
            receiveOpponentFaultCount = receiveOpponentFaultCount + if (!isLocalServe && receiverHitCount == 0 && localWon) 1 else 0,
            within3Won = within3Won + if (localWon && totalShotCount in 1..3) 1 else 0,
            within5Won = within5Won + if (localWon && totalShotCount in 1..5) 1 else 0,
            sixToNineWon = sixToNineWon + if (localWon && totalShotCount in 6..9) 1 else 0,
            tenPlusWon = tenPlusWon + if (localWon && totalShotCount >= 10) 1 else 0
        )
    }

    // Records only the rally-length win outcome for non-serving/non-receiving doubles teammates.
    fun withRallyLengthOutcome(
        won: Boolean,
        totalShotCount: Int
    ): PointWinStatsEmbedded {
        if (!won || totalShotCount <= 0) return this
        return copy(
            within3Won = within3Won + if (totalShotCount in 1..3) 1 else 0,
            within5Won = within5Won + if (totalShotCount in 1..5) 1 else 0,
            sixToNineWon = sixToNineWon + if (totalShotCount in 6..9) 1 else 0,
            tenPlusWon = tenPlusWon + if (totalShotCount >= 10) 1 else 0
        )
    }
}

// Per-category decided and won shot counts embedded on matches for local and opponent POVs.
data class ShotCategoryWinStatsEmbedded(
    val serveDecidedShots: Int = 0,
    val serveWonShots: Int = 0,
    val rallyDecidedShots: Int = 0,
    val rallyWonShots: Int = 0,
    val fhDecidedShots: Int = 0,
    val fhWonShots: Int = 0,
    val midDecidedShots: Int = 0,
    val midWonShots: Int = 0,
    val bhDecidedShots: Int = 0,
    val bhWonShots: Int = 0,
    val topspinDecidedShots: Int = 0,
    val topspinWonShots: Int = 0,
    val chopDecidedShots: Int = 0,
    val chopWonShots: Int = 0,
    val flatDecidedShots: Int = 0,
    val flatWonShots: Int = 0,
    val pendulumTopspinDecidedShots: Int = 0,
    val pendulumTopspinWonShots: Int = 0,
    val pendulumSidespinDecidedShots: Int = 0,
    val pendulumSidespinWonShots: Int = 0,
    val pendulumBackspinDecidedShots: Int = 0,
    val pendulumBackspinWonShots: Int = 0,
    val revPendulumTopspinDecidedShots: Int = 0,
    val revPendulumTopspinWonShots: Int = 0,
    val revPendulumSidespinDecidedShots: Int = 0,
    val revPendulumSidespinWonShots: Int = 0,
    val revPendulumBackspinDecidedShots: Int = 0,
    val revPendulumBackspinWonShots: Int = 0,
    val straightTopspinServeDecidedShots: Int = 0,
    val straightTopspinServeWonShots: Int = 0,
    val straightBackspinServeDecidedShots: Int = 0,
    val straightBackspinServeWonShots: Int = 0,
    val flatServeDecidedShots: Int = 0,
    val flatServeWonShots: Int = 0,
    val serveHeavyDecidedShots: Int = 0,
    val serveHeavyWonShots: Int = 0,
    val serveLightDecidedShots: Int = 0,
    val serveLightWonShots: Int = 0,
    val serveFlatTierDecidedShots: Int = 0,
    val serveFlatTierWonShots: Int = 0,
    val heavyLoopDecidedShots: Int = 0,
    val heavyLoopWonShots: Int = 0,
    val lightTopspinDecidedShots: Int = 0,
    val lightTopspinWonShots: Int = 0,
    val fastDriveDecidedShots: Int = 0,
    val fastDriveWonShots: Int = 0,
    val flatBlockDecidedShots: Int = 0,
    val flatBlockWonShots: Int = 0,
    val pushLightChopDecidedShots: Int = 0,
    val pushLightChopWonShots: Int = 0,
    val heavyChopDecidedShots: Int = 0,
    val heavyChopWonShots: Int = 0
) {
    // Sums two ShotCategoryWinStatsEmbedded instances field by field.
    fun mergeWith(delta: ShotCategoryWinStatsEmbedded): ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded(
        serveDecidedShots = serveDecidedShots + delta.serveDecidedShots,
        serveWonShots = serveWonShots + delta.serveWonShots,
        rallyDecidedShots = rallyDecidedShots + delta.rallyDecidedShots,
        rallyWonShots = rallyWonShots + delta.rallyWonShots,
        fhDecidedShots = fhDecidedShots + delta.fhDecidedShots,
        fhWonShots = fhWonShots + delta.fhWonShots,
        midDecidedShots = midDecidedShots + delta.midDecidedShots,
        midWonShots = midWonShots + delta.midWonShots,
        bhDecidedShots = bhDecidedShots + delta.bhDecidedShots,
        bhWonShots = bhWonShots + delta.bhWonShots,
        topspinDecidedShots = topspinDecidedShots + delta.topspinDecidedShots,
        topspinWonShots = topspinWonShots + delta.topspinWonShots,
        chopDecidedShots = chopDecidedShots + delta.chopDecidedShots,
        chopWonShots = chopWonShots + delta.chopWonShots,
        flatDecidedShots = flatDecidedShots + delta.flatDecidedShots,
        flatWonShots = flatWonShots + delta.flatWonShots,
        pendulumTopspinDecidedShots = pendulumTopspinDecidedShots + delta.pendulumTopspinDecidedShots,
        pendulumTopspinWonShots = pendulumTopspinWonShots + delta.pendulumTopspinWonShots,
        pendulumSidespinDecidedShots = pendulumSidespinDecidedShots + delta.pendulumSidespinDecidedShots,
        pendulumSidespinWonShots = pendulumSidespinWonShots + delta.pendulumSidespinWonShots,
        pendulumBackspinDecidedShots = pendulumBackspinDecidedShots + delta.pendulumBackspinDecidedShots,
        pendulumBackspinWonShots = pendulumBackspinWonShots + delta.pendulumBackspinWonShots,
        revPendulumTopspinDecidedShots = revPendulumTopspinDecidedShots + delta.revPendulumTopspinDecidedShots,
        revPendulumTopspinWonShots = revPendulumTopspinWonShots + delta.revPendulumTopspinWonShots,
        revPendulumSidespinDecidedShots = revPendulumSidespinDecidedShots + delta.revPendulumSidespinDecidedShots,
        revPendulumSidespinWonShots = revPendulumSidespinWonShots + delta.revPendulumSidespinWonShots,
        revPendulumBackspinDecidedShots = revPendulumBackspinDecidedShots + delta.revPendulumBackspinDecidedShots,
        revPendulumBackspinWonShots = revPendulumBackspinWonShots + delta.revPendulumBackspinWonShots,
        straightTopspinServeDecidedShots = straightTopspinServeDecidedShots + delta.straightTopspinServeDecidedShots,
        straightTopspinServeWonShots = straightTopspinServeWonShots + delta.straightTopspinServeWonShots,
        straightBackspinServeDecidedShots = straightBackspinServeDecidedShots + delta.straightBackspinServeDecidedShots,
        straightBackspinServeWonShots = straightBackspinServeWonShots + delta.straightBackspinServeWonShots,
        flatServeDecidedShots = flatServeDecidedShots + delta.flatServeDecidedShots,
        flatServeWonShots = flatServeWonShots + delta.flatServeWonShots,
        serveHeavyDecidedShots = serveHeavyDecidedShots + delta.serveHeavyDecidedShots,
        serveHeavyWonShots = serveHeavyWonShots + delta.serveHeavyWonShots,
        serveLightDecidedShots = serveLightDecidedShots + delta.serveLightDecidedShots,
        serveLightWonShots = serveLightWonShots + delta.serveLightWonShots,
        serveFlatTierDecidedShots = serveFlatTierDecidedShots + delta.serveFlatTierDecidedShots,
        serveFlatTierWonShots = serveFlatTierWonShots + delta.serveFlatTierWonShots,
        heavyLoopDecidedShots = heavyLoopDecidedShots + delta.heavyLoopDecidedShots,
        heavyLoopWonShots = heavyLoopWonShots + delta.heavyLoopWonShots,
        lightTopspinDecidedShots = lightTopspinDecidedShots + delta.lightTopspinDecidedShots,
        lightTopspinWonShots = lightTopspinWonShots + delta.lightTopspinWonShots,
        fastDriveDecidedShots = fastDriveDecidedShots + delta.fastDriveDecidedShots,
        fastDriveWonShots = fastDriveWonShots + delta.fastDriveWonShots,
        flatBlockDecidedShots = flatBlockDecidedShots + delta.flatBlockDecidedShots,
        flatBlockWonShots = flatBlockWonShots + delta.flatBlockWonShots,
        pushLightChopDecidedShots = pushLightChopDecidedShots + delta.pushLightChopDecidedShots,
        pushLightChopWonShots = pushLightChopWonShots + delta.pushLightChopWonShots,
        heavyChopDecidedShots = heavyChopDecidedShots + delta.heavyChopDecidedShots,
        heavyChopWonShots = heavyChopWonShots + delta.heavyChopWonShots
    )

    // Records a single decided shot outcome for either a serve or a rally stroke.
    fun withDecidedShot(shot: ClassifiedShot, won: Boolean): ShotCategoryWinStatsEmbedded {
        val w = if (won) 1 else 0
        if (shot.isServe) {
            val st = shot.serveType
            val tier = shot.serveSpinTier
            return copy(
                serveDecidedShots = serveDecidedShots + 1,
                serveWonShots = serveWonShots + w,
                pendulumTopspinDecidedShots = pendulumTopspinDecidedShots + if (st == ServeType.PENDULUM_TOPSPIN) 1 else 0,
                pendulumTopspinWonShots = pendulumTopspinWonShots + if (st == ServeType.PENDULUM_TOPSPIN) w else 0,
                pendulumSidespinDecidedShots = pendulumSidespinDecidedShots + if (st == ServeType.PENDULUM_SIDESPIN) 1 else 0,
                pendulumSidespinWonShots = pendulumSidespinWonShots + if (st == ServeType.PENDULUM_SIDESPIN) w else 0,
                pendulumBackspinDecidedShots = pendulumBackspinDecidedShots + if (st == ServeType.PENDULUM_BACKSPIN) 1 else 0,
                pendulumBackspinWonShots = pendulumBackspinWonShots + if (st == ServeType.PENDULUM_BACKSPIN) w else 0,
                revPendulumTopspinDecidedShots = revPendulumTopspinDecidedShots + if (st == ServeType.REV_PENDULUM_TOPSPIN) 1 else 0,
                revPendulumTopspinWonShots = revPendulumTopspinWonShots + if (st == ServeType.REV_PENDULUM_TOPSPIN) w else 0,
                revPendulumSidespinDecidedShots = revPendulumSidespinDecidedShots + if (st == ServeType.REV_PENDULUM_SIDESPIN) 1 else 0,
                revPendulumSidespinWonShots = revPendulumSidespinWonShots + if (st == ServeType.REV_PENDULUM_SIDESPIN) w else 0,
                revPendulumBackspinDecidedShots = revPendulumBackspinDecidedShots + if (st == ServeType.REV_PENDULUM_BACKSPIN) 1 else 0,
                revPendulumBackspinWonShots = revPendulumBackspinWonShots + if (st == ServeType.REV_PENDULUM_BACKSPIN) w else 0,
                straightTopspinServeDecidedShots = straightTopspinServeDecidedShots + if (st == ServeType.TOPSPIN) 1 else 0,
                straightTopspinServeWonShots = straightTopspinServeWonShots + if (st == ServeType.TOPSPIN) w else 0,
                straightBackspinServeDecidedShots = straightBackspinServeDecidedShots + if (st == ServeType.BACKSPIN) 1 else 0,
                straightBackspinServeWonShots = straightBackspinServeWonShots + if (st == ServeType.BACKSPIN) w else 0,
                flatServeDecidedShots = flatServeDecidedShots + if (st == ServeType.FLAT) 1 else 0,
                flatServeWonShots = flatServeWonShots + if (st == ServeType.FLAT) w else 0,
                serveHeavyDecidedShots = serveHeavyDecidedShots + if (tier == ServeSpinTier.HEAVY) 1 else 0,
                serveHeavyWonShots = serveHeavyWonShots + if (tier == ServeSpinTier.HEAVY) w else 0,
                serveLightDecidedShots = serveLightDecidedShots + if (tier == ServeSpinTier.LIGHT) 1 else 0,
                serveLightWonShots = serveLightWonShots + if (tier == ServeSpinTier.LIGHT) w else 0,
                serveFlatTierDecidedShots = serveFlatTierDecidedShots + if (tier == ServeSpinTier.FLAT) 1 else 0,
                serveFlatTierWonShots = serveFlatTierWonShots + if (tier == ServeSpinTier.FLAT) w else 0
            )
        }
        return copy(
            rallyDecidedShots = rallyDecidedShots + 1,
            rallyWonShots = rallyWonShots + w,
            fhDecidedShots = fhDecidedShots + if (shot.wing == Wing.FOREHAND) 1 else 0,
            fhWonShots = fhWonShots + if (shot.wing == Wing.FOREHAND) w else 0,
            midDecidedShots = midDecidedShots + if (shot.wing == Wing.MIDDLE) 1 else 0,
            midWonShots = midWonShots + if (shot.wing == Wing.MIDDLE) w else 0,
            bhDecidedShots = bhDecidedShots + if (shot.wing == Wing.BACKHAND) 1 else 0,
            bhWonShots = bhWonShots + if (shot.wing == Wing.BACKHAND) w else 0,
            topspinDecidedShots = topspinDecidedShots + if (shot.spinType == SpinType.TOPSPIN) 1 else 0,
            topspinWonShots = topspinWonShots + if (shot.spinType == SpinType.TOPSPIN) w else 0,
            chopDecidedShots = chopDecidedShots + if (shot.spinType == SpinType.CHOP) 1 else 0,
            chopWonShots = chopWonShots + if (shot.spinType == SpinType.CHOP) w else 0,
            flatDecidedShots = flatDecidedShots + if (shot.spinType == SpinType.FLAT) 1 else 0,
            flatWonShots = flatWonShots + if (shot.spinType == SpinType.FLAT) w else 0,
            heavyLoopDecidedShots = heavyLoopDecidedShots + if (shot.strokeTier == StrokeTier.HEAVY_LOOP) 1 else 0,
            heavyLoopWonShots = heavyLoopWonShots + if (shot.strokeTier == StrokeTier.HEAVY_LOOP) w else 0,
            lightTopspinDecidedShots = lightTopspinDecidedShots + if (shot.strokeTier == StrokeTier.LIGHT_TOPSPIN) 1 else 0,
            lightTopspinWonShots = lightTopspinWonShots + if (shot.strokeTier == StrokeTier.LIGHT_TOPSPIN) w else 0,
            fastDriveDecidedShots = fastDriveDecidedShots + if (shot.strokeTier == StrokeTier.FAST_DRIVE) 1 else 0,
            fastDriveWonShots = fastDriveWonShots + if (shot.strokeTier == StrokeTier.FAST_DRIVE) w else 0,
            flatBlockDecidedShots = flatBlockDecidedShots + if (shot.strokeTier == StrokeTier.FLAT_BLOCK) 1 else 0,
            flatBlockWonShots = flatBlockWonShots + if (shot.strokeTier == StrokeTier.FLAT_BLOCK) w else 0,
            pushLightChopDecidedShots = pushLightChopDecidedShots + if (shot.strokeTier == StrokeTier.PUSH_LIGHT_CHOP) 1 else 0,
            pushLightChopWonShots = pushLightChopWonShots + if (shot.strokeTier == StrokeTier.PUSH_LIGHT_CHOP) w else 0,
            heavyChopDecidedShots = heavyChopDecidedShots + if (shot.strokeTier == StrokeTier.HEAVY_CHOP) 1 else 0,
            heavyChopWonShots = heavyChopWonShots + if (shot.strokeTier == StrokeTier.HEAVY_CHOP) w else 0
        )
    }
}

// Room entity aggregating all free-hit practice (non-match) shots for a single calendar day.
@Entity(
    tableName = "free_practice_days",
    indices = [
        Index("localWeek"),
        Index("localMonth")
    ]
)
data class FreePracticeDayEntity(
    // Local calendar date bucket (yyyy-MM-dd) serving as the primary key.
    @PrimaryKey val localDate: String,
    // Local ISO week bucket (yyyy-Www).
    val localWeek: String,
    // Local calendar month bucket (yyyy-MM).
    val localMonth: String,
    // Aggregated free-hit practice shot, speed, spin, category, and rally-length metrics.
    @Embedded val stats: SessionStatsEmbedded = SessionStatsEmbedded()
)

// Room entity representing a multiplayer match with pre-aggregated local and opponent statistics.
@Entity(
    tableName = "matches",
    indices = [
        Index("localDate"),
        Index("localWeek"),
        Index("localMonth"),
        Index("startedAtMs"),
        Index("opponentName"),
        Index("isCollected")
    ]
)
data class MatchEntity(
    // Unique match ID supplied by the ETT server payload.
    @PrimaryKey val matchId: String,
    // Local calendar date bucket (yyyy-MM-dd) when the match started.
    val localDate: String,
    // Local ISO week bucket (yyyy-Www) when the match started.
    val localWeek: String,
    // Local calendar month bucket (yyyy-MM) when the match started.
    val localMonth: String,
    // Opponent's display name for this match.
    val opponentName: String,
    // Opponent's ELO rating string at match time, if provided.
    val opponentElo: String?,
    // Opponent's detected dominant hand (RIGHT or LEFT), if known.
    val opponentHand: String? = null,
    // Whether the match was a ranked game.
    val isRanked: Boolean,
    // True if the local player won, false if lost, or null if unfinished.
    val isWinner: Boolean?,
    // Number of completed games/sets won by the local player.
    val localSetsWon: Int = 0,
    // Number of completed games/sets won by the opponent.
    val opponentSetsWon: Int = 0,
    // Normalized set-by-set score string in local-opponent order (e.g. "11-8, 11-9").
    val roundScores: String? = null,
    // Match start timestamp in epoch milliseconds.
    val startedAtMs: Long,
    // Match end or latest update timestamp in epoch milliseconds.
    val endedAtMs: Long,
    // Whether the user marked this match as saved in their collection.
    val isCollected: Boolean = false,
    // Whether the match is a doubles match (4 players).
    val isDoubles: Boolean = false,
    // Best-of set count reported by match snapshots (e.g., 3 or 5), if known.
    val bestOf: Int? = null,
    // True when the match ended incomplete or forfeited before either side clinched.
    val isIncomplete: Boolean = false,
    // JSON-encoded list of per-player doubles stats (Local, Partner, Opponent 1, Opponent 2).
    val doublesPlayersJson: String? = null,
    // Local player's aggregated shot, speed, spin, category, and rally-length metrics.
    @Embedded val stats: SessionStatsEmbedded = SessionStatsEmbedded(),
    // Local player's point-level serve, receive, fault, and rally-length win metrics.
    @Embedded val pointWins: PointWinStatsEmbedded = PointWinStatsEmbedded(),
    // Local player's per-category decided/won shot counts.
    @Embedded val shotWins: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded(),
    // Opponent's aggregated shot, speed, spin, category, and rally-length metrics.
    @Embedded(prefix = "opp_") val opponentStats: SessionStatsEmbedded = SessionStatsEmbedded(),
    // Opponent's per-category decided/won shot counts.
    @Embedded(prefix = "opp_") val opponentShotWins: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded()
) {
    // True when zero sets were completed or the match ended incomplete/forfeited.
    val isInvalid: Boolean get() = isIncomplete || (localSetsWon == 0 && opponentSetsWon == 0)

    // Decoded per-player statistics list for doubles matches.
    val doublesPlayers: List<DoublesPlayerStats>
        get() = DoublesPlayerStatsCodec.decode(doublesPlayersJson)
}

// Per-player aggregated shot, point, and category win-rate statistics for a doubles match.
data class DoublesPlayerStats(
    // ETT user ID identifying this player.
    val playerId: String,
    // Display username for this player.
    val playerName: String,
    // Player ELO rating string at match time, if known.
    val elo: String? = null,
    // Detected dominant paddle hand ("RIGHT" / "LEFT"), if known.
    val hand: String? = null,
    // Role of this player relative to the local user.
    val role: DoublesPlayerRole,
    // Aggregated shot, speed, spin, and rally-length metrics for this player.
    val stats: SessionStatsEmbedded = SessionStatsEmbedded(),
    // Individual serve/receive point and rally-length win metrics for this player.
    val pointWins: PointWinStatsEmbedded = PointWinStatsEmbedded(),
    // Per-category decided/won shot metrics for this player.
    val shotWins: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded()
) {
    // Pre-computed win-rate breakdown for displaying this player's perspective in MatchDetailView.
    val winRates: MatchShotWinRateSummary
        get() = MatchShotWinRateSummary.fromAggregates(stats, pointWins, shotWins)

    // Merges incremental delta stats into this player's accumulated record.
    fun mergeWith(delta: DoublesPlayerStats): DoublesPlayerStats = DoublesPlayerStats(
        playerId = playerId,
        playerName = if (delta.playerName.isNotBlank()) delta.playerName else playerName,
        elo = delta.elo ?: elo,
        hand = delta.hand ?: hand,
        role = role,
        stats = stats.mergeWith(delta.stats),
        pointWins = pointWins.mergeWith(delta.pointWins),
        shotWins = shotWins.mergeWith(delta.shotWins)
    )
}

// JSON serializer/deserializer for storing per-player doubles stats in SQLite.
object DoublesPlayerStatsCodec {
    // Encodes a list of DoublesPlayerStats into a compact JSON string, or null when empty.
    fun encode(players: List<DoublesPlayerStats>): String? {
        if (players.isEmpty()) return null
        val arr = JSONArray()
        for (p in players) {
            arr.put(
                JSONObject()
                    .put("playerId", p.playerId)
                    .put("playerName", p.playerName)
                    .put("elo", p.elo ?: JSONObject.NULL)
                    .put("hand", p.hand ?: JSONObject.NULL)
                    .put("role", p.role.name)
                    .put("stats", encodeSessionStats(p.stats))
                    .put("pointWins", encodePointWins(p.pointWins))
                    .put("shotWins", encodeShotWins(p.shotWins))
            )
        }
        return arr.toString()
    }

    // Decodes a JSON string back into a list of DoublesPlayerStats ordered by role.
    fun decode(json: String?): List<DoublesPlayerStats> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val role = runCatching { DoublesPlayerRole.valueOf(obj.optString("role")) }
                        .getOrDefault(DoublesPlayerRole.OPPONENT_1)
                    add(
                        DoublesPlayerStats(
                            playerId = obj.optString("playerId"),
                            playerName = obj.optString("playerName"),
                            elo = obj.optString("elo").takeIf { it.isNotEmpty() && it != "null" },
                            hand = obj.optString("hand").takeIf { it.isNotEmpty() && it != "null" },
                            role = role,
                            stats = decodeSessionStats(obj.optJSONObject("stats")),
                            pointWins = decodePointWins(obj.optJSONObject("pointWins")),
                            shotWins = decodeShotWins(obj.optJSONObject("shotWins"))
                        )
                    )
                }
            }.sortedBy { it.role.ordinal }
        }.getOrDefault(emptyList())
    }

    // Merges existing and delta per-player doubles stats lists keyed by playerId.
    fun mergeLists(
        existing: List<DoublesPlayerStats>,
        delta: List<DoublesPlayerStats>
    ): List<DoublesPlayerStats> {
        if (delta.isEmpty()) return existing
        if (existing.isEmpty()) return delta.sortedBy { it.role.ordinal }
        val map = linkedMapOf<String, DoublesPlayerStats>()
        for (p in existing) {
            map[p.playerId] = p
        }
        for (d in delta) {
            val cur = map[d.playerId]
            map[d.playerId] = cur?.mergeWith(d) ?: d
        }
        return map.values.sortedBy { it.role.ordinal }
    }

    // Serializes SessionStatsEmbedded into a JSONObject.
    private fun encodeSessionStats(s: SessionStatsEmbedded): JSONObject = JSONObject()
        .put("totalRallyShots", s.totalRallyShots)
        .put("serveCount", s.serveCount)
        .put("ballMachineCount", s.ballMachineCount)
        .put("forehandCount", s.forehandCount)
        .put("middleCount", s.middleCount)
        .put("backhandCount", s.backhandCount)
        .put("topspinCount", s.topspinCount)
        .put("chopCount", s.chopCount)
        .put("flatCount", s.flatCount)
        .put("sumRallySpeedMps", s.sumRallySpeedMps)
        .put("maxSpeedMps", s.maxSpeedMps.toDouble())
        .put("maxTopRevPerSec", s.maxTopRevPerSec.toDouble())
        .put("maxBackRevPerSec", s.maxBackRevPerSec.toDouble())
        .put("maxSideRevPerSec", s.maxSideRevPerSec.toDouble())
        .put("pendulumTopspinCount", s.pendulumTopspinCount)
        .put("pendulumSidespinCount", s.pendulumSidespinCount)
        .put("pendulumBackspinCount", s.pendulumBackspinCount)
        .put("revPendulumTopspinCount", s.revPendulumTopspinCount)
        .put("revPendulumSidespinCount", s.revPendulumSidespinCount)
        .put("revPendulumBackspinCount", s.revPendulumBackspinCount)
        .put("straightTopspinServeCount", s.straightTopspinServeCount)
        .put("straightBackspinServeCount", s.straightBackspinServeCount)
        .put("flatServeCount", s.flatServeCount)
        .put("serveHeavyCount", s.serveHeavyCount)
        .put("serveLightCount", s.serveLightCount)
        .put("serveFlatTierCount", s.serveFlatTierCount)
        .put("heavyLoopCount", s.heavyLoopCount)
        .put("lightTopspinCount", s.lightTopspinCount)
        .put("fastDriveCount", s.fastDriveCount)
        .put("flatBlockCount", s.flatBlockCount)
        .put("pushLightChopCount", s.pushLightChopCount)
        .put("heavyChopCount", s.heavyChopCount)
        .put("totalRallies", s.totalRallies)
        .put("within3Count", s.within3Count)
        .put("within5Count", s.within5Count)
        .put("sixToNineCount", s.sixToNineCount)
        .put("tenPlusCount", s.tenPlusCount)

    // Deserializes SessionStatsEmbedded from a JSONObject.
    private fun decodeSessionStats(o: JSONObject?): SessionStatsEmbedded {
        if (o == null) return SessionStatsEmbedded()
        return SessionStatsEmbedded(
            totalRallyShots = o.optInt("totalRallyShots"),
            serveCount = o.optInt("serveCount"),
            ballMachineCount = o.optInt("ballMachineCount"),
            forehandCount = o.optInt("forehandCount"),
            middleCount = o.optInt("middleCount"),
            backhandCount = o.optInt("backhandCount"),
            topspinCount = o.optInt("topspinCount"),
            chopCount = o.optInt("chopCount"),
            flatCount = o.optInt("flatCount"),
            sumRallySpeedMps = o.optDouble("sumRallySpeedMps", 0.0),
            maxSpeedMps = o.optDouble("maxSpeedMps", 0.0).toFloat(),
            maxTopRevPerSec = o.optDouble("maxTopRevPerSec", 0.0).toFloat(),
            maxBackRevPerSec = o.optDouble("maxBackRevPerSec", 0.0).toFloat(),
            maxSideRevPerSec = o.optDouble("maxSideRevPerSec", 0.0).toFloat(),
            pendulumTopspinCount = o.optInt("pendulumTopspinCount"),
            pendulumSidespinCount = o.optInt("pendulumSidespinCount"),
            pendulumBackspinCount = o.optInt("pendulumBackspinCount"),
            revPendulumTopspinCount = o.optInt("revPendulumTopspinCount"),
            revPendulumSidespinCount = o.optInt("revPendulumSidespinCount"),
            revPendulumBackspinCount = o.optInt("revPendulumBackspinCount"),
            straightTopspinServeCount = o.optInt("straightTopspinServeCount"),
            straightBackspinServeCount = o.optInt("straightBackspinServeCount"),
            flatServeCount = o.optInt("flatServeCount"),
            serveHeavyCount = o.optInt("serveHeavyCount"),
            serveLightCount = o.optInt("serveLightCount"),
            serveFlatTierCount = o.optInt("serveFlatTierCount"),
            heavyLoopCount = o.optInt("heavyLoopCount"),
            lightTopspinCount = o.optInt("lightTopspinCount"),
            fastDriveCount = o.optInt("fastDriveCount"),
            flatBlockCount = o.optInt("flatBlockCount"),
            pushLightChopCount = o.optInt("pushLightChopCount"),
            heavyChopCount = o.optInt("heavyChopCount"),
            totalRallies = o.optInt("totalRallies"),
            within3Count = o.optInt("within3Count"),
            within5Count = o.optInt("within5Count"),
            sixToNineCount = o.optInt("sixToNineCount"),
            tenPlusCount = o.optInt("tenPlusCount")
        )
    }

    // Serializes PointWinStatsEmbedded into a JSONObject.
    private fun encodePointWins(p: PointWinStatsEmbedded): JSONObject = JSONObject()
        .put("serveTotalPoints", p.serveTotalPoints)
        .put("serveWonPoints", p.serveWonPoints)
        .put("serveUnreturnedCount", p.serveUnreturnedCount)
        .put("serveFaultCount", p.serveFaultCount)
        .put("receiveTotalPoints", p.receiveTotalPoints)
        .put("receiveWonPoints", p.receiveWonPoints)
        .put("receiveErrorCount", p.receiveErrorCount)
        .put("receiveOpponentFaultCount", p.receiveOpponentFaultCount)
        .put("within3Won", p.within3Won)
        .put("within5Won", p.within5Won)
        .put("sixToNineWon", p.sixToNineWon)
        .put("tenPlusWon", p.tenPlusWon)

    // Deserializes PointWinStatsEmbedded from a JSONObject.
    private fun decodePointWins(o: JSONObject?): PointWinStatsEmbedded {
        if (o == null) return PointWinStatsEmbedded()
        return PointWinStatsEmbedded(
            serveTotalPoints = o.optInt("serveTotalPoints"),
            serveWonPoints = o.optInt("serveWonPoints"),
            serveUnreturnedCount = o.optInt("serveUnreturnedCount"),
            serveFaultCount = o.optInt("serveFaultCount"),
            receiveTotalPoints = o.optInt("receiveTotalPoints"),
            receiveWonPoints = o.optInt("receiveWonPoints"),
            receiveErrorCount = o.optInt("receiveErrorCount"),
            receiveOpponentFaultCount = o.optInt("receiveOpponentFaultCount"),
            within3Won = o.optInt("within3Won"),
            within5Won = o.optInt("within5Won"),
            sixToNineWon = o.optInt("sixToNineWon"),
            tenPlusWon = o.optInt("tenPlusWon")
        )
    }

    // Serializes ShotCategoryWinStatsEmbedded into a JSONObject.
    private fun encodeShotWins(s: ShotCategoryWinStatsEmbedded): JSONObject = JSONObject()
        .put("serveDecidedShots", s.serveDecidedShots)
        .put("serveWonShots", s.serveWonShots)
        .put("rallyDecidedShots", s.rallyDecidedShots)
        .put("rallyWonShots", s.rallyWonShots)
        .put("fhDecidedShots", s.fhDecidedShots)
        .put("fhWonShots", s.fhWonShots)
        .put("midDecidedShots", s.midDecidedShots)
        .put("midWonShots", s.midWonShots)
        .put("bhDecidedShots", s.bhDecidedShots)
        .put("bhWonShots", s.bhWonShots)
        .put("topspinDecidedShots", s.topspinDecidedShots)
        .put("topspinWonShots", s.topspinWonShots)
        .put("chopDecidedShots", s.chopDecidedShots)
        .put("chopWonShots", s.chopWonShots)
        .put("flatDecidedShots", s.flatDecidedShots)
        .put("flatWonShots", s.flatWonShots)
        .put("pendulumTopspinDecidedShots", s.pendulumTopspinDecidedShots)
        .put("pendulumTopspinWonShots", s.pendulumTopspinWonShots)
        .put("pendulumSidespinDecidedShots", s.pendulumSidespinDecidedShots)
        .put("pendulumSidespinWonShots", s.pendulumSidespinWonShots)
        .put("pendulumBackspinDecidedShots", s.pendulumBackspinDecidedShots)
        .put("pendulumBackspinWonShots", s.pendulumBackspinWonShots)
        .put("revPendulumTopspinDecidedShots", s.revPendulumTopspinDecidedShots)
        .put("revPendulumTopspinWonShots", s.revPendulumTopspinWonShots)
        .put("revPendulumSidespinDecidedShots", s.revPendulumSidespinDecidedShots)
        .put("revPendulumSidespinWonShots", s.revPendulumSidespinWonShots)
        .put("revPendulumBackspinDecidedShots", s.revPendulumBackspinDecidedShots)
        .put("revPendulumBackspinWonShots", s.revPendulumBackspinWonShots)
        .put("straightTopspinServeDecidedShots", s.straightTopspinServeDecidedShots)
        .put("straightTopspinServeWonShots", s.straightTopspinServeWonShots)
        .put("straightBackspinServeDecidedShots", s.straightBackspinServeDecidedShots)
        .put("straightBackspinServeWonShots", s.straightBackspinServeWonShots)
        .put("flatServeDecidedShots", s.flatServeDecidedShots)
        .put("flatServeWonShots", s.flatServeWonShots)
        .put("serveHeavyDecidedShots", s.serveHeavyDecidedShots)
        .put("serveHeavyWonShots", s.serveHeavyWonShots)
        .put("serveLightDecidedShots", s.serveLightDecidedShots)
        .put("serveLightWonShots", s.serveLightWonShots)
        .put("serveFlatTierDecidedShots", s.serveFlatTierDecidedShots)
        .put("serveFlatTierWonShots", s.serveFlatTierWonShots)
        .put("heavyLoopDecidedShots", s.heavyLoopDecidedShots)
        .put("heavyLoopWonShots", s.heavyLoopWonShots)
        .put("lightTopspinDecidedShots", s.lightTopspinDecidedShots)
        .put("lightTopspinWonShots", s.lightTopspinWonShots)
        .put("fastDriveDecidedShots", s.fastDriveDecidedShots)
        .put("fastDriveWonShots", s.fastDriveWonShots)
        .put("flatBlockDecidedShots", s.flatBlockDecidedShots)
        .put("flatBlockWonShots", s.flatBlockWonShots)
        .put("pushLightChopDecidedShots", s.pushLightChopDecidedShots)
        .put("pushLightChopWonShots", s.pushLightChopWonShots)
        .put("heavyChopDecidedShots", s.heavyChopDecidedShots)
        .put("heavyChopWonShots", s.heavyChopWonShots)

    // Deserializes ShotCategoryWinStatsEmbedded from a JSONObject.
    private fun decodeShotWins(o: JSONObject?): ShotCategoryWinStatsEmbedded {
        if (o == null) return ShotCategoryWinStatsEmbedded()
        return ShotCategoryWinStatsEmbedded(
            serveDecidedShots = o.optInt("serveDecidedShots"),
            serveWonShots = o.optInt("serveWonShots"),
            rallyDecidedShots = o.optInt("rallyDecidedShots"),
            rallyWonShots = o.optInt("rallyWonShots"),
            fhDecidedShots = o.optInt("fhDecidedShots"),
            fhWonShots = o.optInt("fhWonShots"),
            midDecidedShots = o.optInt("midDecidedShots"),
            midWonShots = o.optInt("midWonShots"),
            bhDecidedShots = o.optInt("bhDecidedShots"),
            bhWonShots = o.optInt("bhWonShots"),
            topspinDecidedShots = o.optInt("topspinDecidedShots"),
            topspinWonShots = o.optInt("topspinWonShots"),
            chopDecidedShots = o.optInt("chopDecidedShots"),
            chopWonShots = o.optInt("chopWonShots"),
            flatDecidedShots = o.optInt("flatDecidedShots"),
            flatWonShots = o.optInt("flatWonShots"),
            pendulumTopspinDecidedShots = o.optInt("pendulumTopspinDecidedShots"),
            pendulumTopspinWonShots = o.optInt("pendulumTopspinWonShots"),
            pendulumSidespinDecidedShots = o.optInt("pendulumSidespinDecidedShots"),
            pendulumSidespinWonShots = o.optInt("pendulumSidespinWonShots"),
            pendulumBackspinDecidedShots = o.optInt("pendulumBackspinDecidedShots"),
            pendulumBackspinWonShots = o.optInt("pendulumBackspinWonShots"),
            revPendulumTopspinDecidedShots = o.optInt("revPendulumTopspinDecidedShots"),
            revPendulumTopspinWonShots = o.optInt("revPendulumTopspinWonShots"),
            revPendulumSidespinDecidedShots = o.optInt("revPendulumSidespinDecidedShots"),
            revPendulumSidespinWonShots = o.optInt("revPendulumSidespinWonShots"),
            revPendulumBackspinDecidedShots = o.optInt("revPendulumBackspinDecidedShots"),
            revPendulumBackspinWonShots = o.optInt("revPendulumBackspinWonShots"),
            straightTopspinServeDecidedShots = o.optInt("straightTopspinServeDecidedShots"),
            straightTopspinServeWonShots = o.optInt("straightTopspinServeWonShots"),
            straightBackspinServeDecidedShots = o.optInt("straightBackspinServeDecidedShots"),
            straightBackspinServeWonShots = o.optInt("straightBackspinServeWonShots"),
            flatServeDecidedShots = o.optInt("flatServeDecidedShots"),
            flatServeWonShots = o.optInt("flatServeWonShots"),
            serveHeavyDecidedShots = o.optInt("serveHeavyDecidedShots"),
            serveHeavyWonShots = o.optInt("serveHeavyWonShots"),
            serveLightDecidedShots = o.optInt("serveLightDecidedShots"),
            serveLightWonShots = o.optInt("serveLightWonShots"),
            serveFlatTierDecidedShots = o.optInt("serveFlatTierDecidedShots"),
            serveFlatTierWonShots = o.optInt("serveFlatTierWonShots"),
            heavyLoopDecidedShots = o.optInt("heavyLoopDecidedShots"),
            heavyLoopWonShots = o.optInt("heavyLoopWonShots"),
            lightTopspinDecidedShots = o.optInt("lightTopspinDecidedShots"),
            lightTopspinWonShots = o.optInt("lightTopspinWonShots"),
            fastDriveDecidedShots = o.optInt("fastDriveDecidedShots"),
            fastDriveWonShots = o.optInt("fastDriveWonShots"),
            flatBlockDecidedShots = o.optInt("flatBlockDecidedShots"),
            flatBlockWonShots = o.optInt("flatBlockWonShots"),
            pushLightChopDecidedShots = o.optInt("pushLightChopDecidedShots"),
            pushLightChopWonShots = o.optInt("pushLightChopWonShots"),
            heavyChopDecidedShots = o.optInt("heavyChopDecidedShots"),
            heavyChopWonShots = o.optInt("heavyChopWonShots")
        )
    }
}
