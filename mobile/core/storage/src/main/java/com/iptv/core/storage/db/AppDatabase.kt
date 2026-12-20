package com.iptv.core.storage.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.iptv.core.storage.dao.CategoryDao
import com.iptv.core.storage.dao.ChannelDao
import com.iptv.core.storage.dao.ChannelRemoteDao
import com.iptv.core.storage.dao.DownloadDao
import com.iptv.core.storage.dao.PlaybackHistoryDao
import com.iptv.core.storage.dao.ProgrammeDao
import com.iptv.core.storage.dao.SourceDao
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.core.storage.entity.CategoryStagingEntity
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.ChannelFtsEntity
import com.iptv.core.storage.entity.ChannelStagingEntity
import com.iptv.core.storage.entity.DownloadEntity
import com.iptv.core.storage.entity.PlaybackHistoryEntity
import com.iptv.core.storage.entity.ProgrammeEntity
import com.iptv.core.storage.entity.ProgrammeFtsEntity
import com.iptv.core.storage.entity.SourceEntity

@Database(
    entities = [
        SourceEntity::class,
        CategoryEntity::class,
        ChannelEntity::class,
        ProgrammeEntity::class,
        PlaybackHistoryEntity::class,
        ChannelStagingEntity::class,
        CategoryStagingEntity::class,
        ChannelFtsEntity::class,
        ProgrammeFtsEntity::class,
        DownloadEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sourceDao(): SourceDao
    abstract fun categoryDao(): CategoryDao
    abstract fun channelDao(): ChannelDao
    abstract fun channelRemoteDao(): ChannelRemoteDao
    abstract fun programmeDao(): ProgrammeDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun downloadDao(): DownloadDao
}
