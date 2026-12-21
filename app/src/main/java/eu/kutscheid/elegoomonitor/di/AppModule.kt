package eu.kutscheid.elegoomonitor.di

import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.KoinApplication
import org.koin.core.annotation.Module

/**
 * Collects every class annotated with `@Singleton`, `@Factory`, `@KoinViewModel` or `@KoinWorker`
 * in the app. The Koin compiler plugin builds the definitions and checks at compile time that every
 * dependency is provided.
 */
@Module
@ComponentScan("eu.kutscheid.elegoomonitor")
class AppModule

@KoinApplication(modules = [AppModule::class])
object ElegooMonitorKoinApp
