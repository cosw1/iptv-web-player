package com.iptv.feature.source.di

import com.iptv.core.common.xtream.XtreamApi
import com.iptv.feature.source.data.xtream.XtreamClient
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class XtreamApiModule {
    @Binds
    abstract fun bindXtreamApi(impl: XtreamClient): XtreamApi
}
