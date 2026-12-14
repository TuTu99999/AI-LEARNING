package com.danghung.elearning.learning

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.*
import com.danghung.elearning.App
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName="learning_cache", primaryKeys=["owner","kind","itemId"])
data class LearningCacheEntry(val owner: String, val kind: String, val itemId: String, val payload: String, val updatedAt: Long = System.currentTimeMillis())

@Dao
interface LearningCacheDao {
    @Query("SELECT * FROM learning_cache WHERE owner=:owner AND kind=:kind ORDER BY updatedAt DESC")
    fun list(owner: String, kind: String): List<LearningCacheEntry>
    @Query("SELECT * FROM learning_cache WHERE owner=:owner AND kind=:kind AND itemId=:id LIMIT 1")
    fun get(owner: String, kind: String, id: String): LearningCacheEntry?
    @Insert(onConflict=OnConflictStrategy.REPLACE) fun put(entry: LearningCacheEntry)
    @Query("DELETE FROM learning_cache WHERE owner=:owner") fun clearOwner(owner: String)
}

@Database(entities=[LearningCacheEntry::class],version=1,exportSchema=false)
abstract class LearningDatabase : RoomDatabase() { abstract fun cache(): LearningCacheDao }

object LearningCache {
    @Volatile private var instance: LearningDatabase? = null
    fun database(): LearningDatabase = instance ?: synchronized(this) {
        instance ?: createDatabase(App.instance,"learning-cache.db").also { instance=it }
    }
    fun createDatabase(context: Context, name: String): LearningDatabase {
        System.loadLibrary("sqlcipher")
        return Room.databaseBuilder(context.applicationContext,LearningDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(DatabasePassphrase.load(context)))
            .build()
    }
}

/** Only a Keystore-wrapped random DB passphrase is stored on disk. */
private object DatabasePassphrase {
    private const val ALIAS="easyenglish-learning-cache-aes"
    @Synchronized fun load(context: Context): ByteArray {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key=(store.getKey(ALIAS,null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
        val preferences=context.getSharedPreferences("learning-cache-key",Context.MODE_PRIVATE)
        val wrapped=preferences.getString("wrapped",null)
        val iv=preferences.getString("iv",null)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        if(wrapped!=null && iv!=null) {
            cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
            return cipher.doFinal(Base64.decode(wrapped,Base64.NO_WRAP))
        }
        val passphrase=ByteArray(32).also { SecureRandom().nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE,key)
        val encrypted=cipher.doFinal(passphrase)
        check(preferences.edit().putString("wrapped",Base64.encodeToString(encrypted,Base64.NO_WRAP))
            .putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).commit()) { "Could not persist encrypted cache key" }
        return passphrase
    }
}
