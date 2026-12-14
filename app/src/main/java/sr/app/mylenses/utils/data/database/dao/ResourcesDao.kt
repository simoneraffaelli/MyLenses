package sr.app.mylenses.utils.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import sr.app.mylenses.utils.data.database.models.ResourceModel

@Dao
interface ResourcesDao {
    @Query("SELECT * FROM resources WHERE filename = :filename")
    suspend fun getResource(filename: String): ResourceModel?

    @Query("SELECT * FROM resources WHERE type = 'lang'")
    suspend fun languages(): List<ResourceModel>

    @Query("DELETE FROM resources WHERE type = 'lang' AND filename NOT IN (:current)")
    suspend fun removeObsoleteLanguages(current: List<String>)

    @Upsert
    suspend fun update(model: ResourceModel)

    @Query("""
        UPDATE resources SET url = :url, sync_date = last_updated
        WHERE filename = :filename AND last_updated = :version
    """)
    suspend fun markInstalled(filename: String, version: Long, url: String): Int
}
