package com.jarvisx.di

import android.content.Context
import androidx.room.Room
import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.security.KeystoreCrypto
import com.jarvisx.core.security.PasswordCrypto
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /** Random 32-byte database passphrase, stored only in wrapped (Keystore-encrypted) form. */
    private fun dbPassphrase(ctx: Context, crypto: KeystoreCrypto): ByteArray {
        val f = File(ctx.noBackupFilesDir, "db.key")
        if (f.exists()) return crypto.decrypt(KeystoreCrypto.DB_KEY, f.readBytes())
        val pass = PasswordCrypto.randomBytes(32)
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(crypto.encrypt(KeystoreCrypto.DB_KEY, pass))
        tmp.renameTo(f)
        return pass
    }

    @Provides @Singleton
    fun db(@ApplicationContext ctx: Context, crypto: KeystoreCrypto): AppDatabase {
        System.loadLibrary("sqlcipher")
        val factory = SupportOpenHelperFactory(dbPassphrase(ctx, crypto))
        return Room.databaseBuilder(ctx, AppDatabase::class.java, "jarvis.db").openHelperFactory(factory).addMigrations(com.jarvisx.core.db.MIGRATION_1_2).build()
    }
}
