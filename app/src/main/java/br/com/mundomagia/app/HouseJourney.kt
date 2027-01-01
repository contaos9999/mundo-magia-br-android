package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import java.time.LocalDate
import java.time.ZoneId

/** Everything the house cup needs is written here: the endings, the mission of the day and nothing else. */
internal object HouseJourney {
    data class Today(val mission: DailyMission, val done: Int, val settled: Boolean)

    fun today(zone: ZoneId = ZoneId.systemDefault()): LocalDate = LocalDate.now(zone)

    /** An ending reached again adds nothing to the points, but it is still today's story. */
    suspend fun ending(db: LocalDatabase, profileId: String, story: String, node: String, date: LocalDate = today()) {
        db.withTransaction {
            val day = date.toEpochDay()
            val record = DeedRecord.ending(story, node, day)
            db.dao().addDeed(HouseDeedRow(profileId, record.deed, record.day))
            val mission = DailyMission.of(day, counts(db, profileId, date))
            if (mission.story?.id == story) finish(db, profileId, day)
        }
    }

    /** The mission of today and how far it is. Finishing it is written once, by whoever looks first. */
    suspend fun look(db: LocalDatabase, profileId: String, date: LocalDate = today()): Today = db.withTransaction {
        val day = date.toEpochDay()
        val counts = counts(db, profileId, date)
        val mission = DailyMission.of(day, counts)
        val settled = db.dao().deeds(profileId).any { it.deed == DeedRecord.mission(day).deed }
        val done = if (settled) mission.goal else mission.done(counts)
        Today(mission, done, settled)
    }

    /** True only when this call was the one that finished the mission. */
    suspend fun settle(db: LocalDatabase, profileId: String, date: LocalDate = today()): Boolean = db.withTransaction {
        val now = look(db, profileId, date)
        !now.settled && now.done >= now.mission.goal && finish(db, profileId, date.toEpochDay())
    }

    private suspend fun finish(db: LocalDatabase, profileId: String, day: Long): Boolean {
        val record = DeedRecord.mission(day)
        return db.dao().addDeed(HouseDeedRow(profileId, record.deed, record.day)) != -1L
    }

    private suspend fun counts(db: LocalDatabase, profileId: String, date: LocalDate): MissionDay {
        val zone = ZoneId.systemDefault()
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val row = db.dao().todayCounts(profileId, from, until)
        return MissionDay(row.practices, row.duels, row.lessons, (SchoolBook.allLessons.size - row.credits).coerceAtLeast(0))
    }
}
