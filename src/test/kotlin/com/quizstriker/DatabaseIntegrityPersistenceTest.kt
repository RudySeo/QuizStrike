package com.quizstriker

import com.quizstriker.testing.testPlayer
import com.quizstriker.match.domain.Match
import com.quizstriker.match.domain.MaxPlayers
import com.quizstriker.match.domain.QuizCount
import com.quizstriker.match.repository.MatchRepository
import com.quizstriker.player.repository.PlayerRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.util.Locale
import javax.sql.DataSource

@PersistenceTest
class DatabaseIntegrityPersistenceTest @Autowired constructor(
    private val dataSource: DataSource,
    private val jdbc: JdbcTemplate,
    private val players: PlayerRepository,
    private val matches: MatchRepository,
) {
    @Test
    fun `database schema matches the six entities and their constraints`() {
        val expectedColumns = mapOf(
            "players" to setOf("id", "nickname", "password_hash"),
            "quizzes" to setOf("id", "question", "answer", "difficulty"),
            "matches" to setOf(
                "id", "host_player_id", "max_players", "quiz_count", "status", "started_at", "ended_at", "created_at",
            ),
            "match_participants" to setOf("id", "match_id", "player_id", "score", "created_at"),
            "match_quizzes" to setOf("id", "match_id", "quiz_id", "board_position", "status", "solved_at"),
            "quiz_results" to setOf(
                "id", "match_quiz_id", "match_participant_id", "wrong_count", "result_type", "earned_score", "started_at",
            ),
        )
        val expectedNullableColumns = mapOf(
            "matches" to setOf("started_at", "ended_at"),
            "match_quizzes" to setOf("solved_at"),
        )
        val expectedForeignKeys = mapOf(
            "matches" to mapOf("host_player_id" to "players"),
            "match_participants" to mapOf("match_id" to "matches", "player_id" to "players"),
            "match_quizzes" to mapOf("match_id" to "matches", "quiz_id" to "quizzes"),
            "quiz_results" to mapOf("match_quiz_id" to "match_quizzes", "match_participant_id" to "match_participants"),
        )
        val expectedUniqueKeys = mapOf(
            "players" to setOf(listOf("nickname")),
            "match_participants" to setOf(listOf("match_id", "player_id")),
            "match_quizzes" to setOf(listOf("match_id", "quiz_id")),
            "quiz_results" to setOf(listOf("match_quiz_id", "match_participant_id")),
        )

        dataSource.connection.use { connection ->
            val metadata = connection.metaData
            val catalog = connection.catalog
            val schema = connection.schema

            expectedColumns.forEach { (table, expected) ->
                val databaseTable = if (metadata.storesUpperCaseIdentifiers()) table.uppercase(Locale.ROOT) else table
                val columns = metadata.getColumns(catalog, schema, databaseTable, null).use { rows ->
                    buildMap {
                        while (rows.next()) {
                            put(rows.getString("COLUMN_NAME").lowercase(Locale.ROOT), rows.getString("IS_NULLABLE"))
                        }
                    }
                }
                assertEquals(expected, columns.keys, "$table columns")
                assertEquals(
                    expectedNullableColumns[table].orEmpty(), columns.filterValues { it == "YES" }.keys,
                    "$table nullable columns",
                )

                val primaryKey = metadata.getPrimaryKeys(catalog, schema, databaseTable).use { rows ->
                    buildSet {
                        while (rows.next()) add(rows.getString("COLUMN_NAME").lowercase(Locale.ROOT))
                    }
                }
                assertEquals(setOf("id"), primaryKey, "$table primary key")

                val foreignKeys = metadata.getImportedKeys(catalog, schema, databaseTable).use { rows ->
                    buildMap {
                        while (rows.next()) {
                            assertEquals("id", rows.getString("PKCOLUMN_NAME").lowercase(Locale.ROOT))
                            val column = rows.getString("FKCOLUMN_NAME").lowercase(Locale.ROOT)
                            val referencedTable = rows.getString("PKTABLE_NAME").lowercase(Locale.ROOT)
                            put(column, referencedTable)
                        }
                    }
                }
                assertEquals(expectedForeignKeys[table].orEmpty(), foreignKeys, "$table foreign keys")

                val indexes = metadata.getIndexInfo(catalog, schema, databaseTable, false, false).use { rows ->
                    buildList {
                        while (rows.next()) {
                            val name = rows.getString("INDEX_NAME") ?: continue
                            val column = rows.getString("COLUMN_NAME") ?: continue
                            add(
                                IndexColumn(
                                    name.lowercase(Locale.ROOT), !rows.getBoolean("NON_UNIQUE"),
                                    rows.getInt("ORDINAL_POSITION"), column.lowercase(Locale.ROOT),
                                ),
                            )
                        }
                    }.groupBy { it.name }
                }
                val uniqueKeys = indexes.values
                    .filter { it.first().unique }
                    .map { parts -> parts.sortedBy { it.position }.map { it.column } }
                    .filterNot { it == listOf("id") }
                    .toSet()
                assertEquals(expectedUniqueKeys[table].orEmpty(), uniqueKeys, "$table unique keys")

                if (table == "match_quizzes") {
                    val boardIndex = indexes.getValue("ix_match_quiz_board_position")
                    assertEquals(
                        listOf("match_id", "board_position", "id"),
                        boardIndex.sortedBy { it.position }.map { it.column },
                    )
                }
            }
        }
    }

    @Test
    fun `database rejects a duplicate primary key`() {
        val player = players.saveAndFlush(testPlayer("기존 플레이어"))

        assertThrows<DataIntegrityViolationException> {
            jdbc.update("INSERT INTO players (id, nickname, password_hash) VALUES (?, ?, ?)", requireNotNull(player.id), "새 플레이어", player.passwordHash)
        }
    }

    @Test
    fun `database rejects a participant referencing a nonexistent player`() {
        val host = players.save(testPlayer("방장"))
        val match = matches.saveAndFlush(Match(host, MaxPlayers.TWO_2, QuizCount.NINE_9))

        assertThrows<DataIntegrityViolationException> {
            jdbc.update(
                "INSERT INTO match_participants (match_id, player_id, score, created_at) VALUES (?, ?, ?, ?)",
                requireNotNull(match.id), -1L, 0, LocalDateTime.of(2026, 12, 16, 12, 0),
            )
        }
    }

    private data class IndexColumn(val name: String, val unique: Boolean, val position: Int, val column: String)
}
