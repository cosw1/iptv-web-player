package com.iptv.feature.cast.di

import com.iptv.core.common.cast.CastController
import com.iptv.feature.cast.CastPlaybackController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class CastModule {
    /**
     * Singleton de proceso compartido entre `PlaybackSessionImpl` y los
     * ViewModels de UI para que el estado Cast, el backdrop y los controles
     * de volumen reflejen siempre la misma sesión.
     */
    @Binds
    @Singleton
    abstract fun bindCastController(impl: CastPlaybackController): CastController
}
