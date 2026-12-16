package com.soundly.cloud

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CloudModule {

    @Provides
    @Singleton
    fun provideBaseOkHttpClient(): OkHttpClient = sharedHttpClient

    @Provides
    @Singleton
    fun provideCloudRepository(@ApplicationContext context: Context): CloudRepository {
        android.util.Log.i("CloudModule", "Proporcionando instancia singleton de CloudRepository")
        return CloudRepository(context)
    }
}
