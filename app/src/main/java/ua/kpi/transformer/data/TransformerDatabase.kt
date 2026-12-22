package ua.kpi.transformer.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "transformers", indices = [Index(value = ["transformerKey"], unique = true)])
data class Transformer(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transformerKey: String, val name: String, val email: String)

@Entity(tableName = "measurements", foreignKeys = [ForeignKey(entity = Transformer::class,
    parentColumns = ["id"], childColumns = ["transformerId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("transformerId"), Index("date")])
data class Measurement(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transformerId: Long, val ratedKva: Int, val actualKva: Double, val temperature: Double, val date: String)

@Entity(tableName = "sensor_cache")
data class SensorPreset(@PrimaryKey val name: String, val temperature: Double)

data class MeasurementRow(val id: Long, val transformerId: Long, val transformer: String, val email: String,
    val ratedKva: Int, val actualKva: Double, val temperature: Double, val date: String, val loadPercent: Double)

data class Summary(val count: Int, val average: Double, val maximum: Double)

@Dao
interface TransformerDao {
    @Query("SELECT * FROM transformers WHERE transformerKey = :key LIMIT 1")
    suspend fun transformerByKey(key: String): Transformer?
    @Insert suspend fun insertTransformer(transformer: Transformer): Long
    @Insert suspend fun insertMeasurement(measurement: Measurement): Long
    @Update suspend fun updateMeasurement(measurement: Measurement): Int
    @Query("DELETE FROM measurements WHERE id = :id") suspend fun deleteMeasurement(id: Long): Int
    // JOIN + обчислюване поле. WHERE та ORDER BY працюють із параметрами.
    @Query("""SELECT f.id, f.transformerId, s.name AS transformer, s.email, f.ratedKva, f.actualKva,
        f.temperature, f.date, f.actualKva * 100.0 / f.ratedKva AS loadPercent
        FROM measurements f JOIN transformers s ON s.id = f.transformerId
        WHERE (instr(lower(s.name), lower(:query)) > 0 OR instr(s.transformerKey, lower(:query)) > 0
        OR instr(s.email, lower(:query)) > 0 OR instr(f.date, :query) > 0)
        AND (:alerts = 0 OR f.actualKva * 100.0 / f.ratedKva > 100.0 OR f.temperature >= 85.0)
        ORDER BY CASE WHEN :sort = 'load' THEN f.actualKva * 100.0 / f.ratedKva END DESC,
        f.date DESC, f.id DESC""")
    fun observeRows(query: String, alerts: Double, sort: String): Flow<List<MeasurementRow>>
    @Query("""SELECT COUNT(*) AS count,
        COALESCE(AVG(actualKva * 100.0 / ratedKva), 0) AS average,
        COALESCE(MAX(actualKva * 100.0 / ratedKva), 0) AS maximum FROM measurements""")
    fun observeSummary(): Flow<Summary>
    @Query("SELECT * FROM sensor_cache ORDER BY temperature DESC") suspend fun cachedPresets(): List<SensorPreset>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun cachePresets(values: List<SensorPreset>)
}

@Database(entities = [Transformer::class, Measurement::class, SensorPreset::class], version = 1, exportSchema = false)
abstract class TransformerDatabase : RoomDatabase() {
    abstract fun dao(): TransformerDao
    companion object {
        @Volatile private var instance: TransformerDatabase? = null
        fun get(context: Context): TransformerDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, TransformerDatabase::class.java,
                "transformer.db").build().also { instance = it }
        }
    }
}
