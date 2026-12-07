package com.wmopener

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class OpenerWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    private fun fg(opened: Int) = if (Build.VERSION.SDK_INT >= 29)
        ForegroundInfo(Notifs.ID_RUN, Notifs.running(applicationContext, opened), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    else ForegroundInfo(Notifs.ID_RUN, Notifs.running(applicationContext, opened))

    private fun marketFg(done: Int, total: Int) = if (Build.VERSION.SDK_INT >= 29)
        ForegroundInfo(Notifs.ID_MARKET, Notifs.market(applicationContext, done, total, false), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    else ForegroundInfo(Notifs.ID_MARKET, Notifs.market(applicationContext, done, total, false))

    override suspend fun getForegroundInfo(): ForegroundInfo =
        if (inputData.getBoolean(KEY_MARKET, false)) marketFg(0, 0) else fg(0)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = Prefs(ctx)
        // Garde : relance la chaîne des passages rapprochés si elle s'est interrompue.
        if (inputData.getBoolean(KEY_WATCHDOG, false)) {
            if (prefs.autoEnabled && prefs.intervalMinutes < 15) enqueueChain(ctx, ExistingWorkPolicy.KEEP)
            return Result.success()
        }
        if (inputData.getBoolean(KEY_MARKET, false)) {
            // Relevé du Marché : après une ouverture en cours, on réessaie plus tard.
            if (!AutoOpener.busy.compareAndSet(false, true)) return if (runAttemptCount < 5) Result.retry() else Result.success()
            try {
                // Barre de progression : notification du service de premier plan (ou simple
                // notification si Android le refuse), et progression lue par l'appli (WorkInfo).
                val nm = androidx.core.app.NotificationManagerCompat.from(ctx)
                if (prefs.notifRun && !(try { setForeground(marketFg(0, 0)); true } catch (_: Exception) { false }))
                    runCatching { nm.notify(Notifs.ID_MARKET, Notifs.market(ctx, 0, 0, false)) }
                val r = withContext(Dispatchers.Main) {
                    AutoOpener.readMarket(ctx, inputData.getBoolean(KEY_FORCE, false)) { done, total, retry ->
                        setProgressAsync(workDataOf(P_DONE to done, P_TOTAL to total, P_RETRY to retry))
                        if (prefs.notifRun) runCatching { nm.notify(Notifs.ID_MARKET, Notifs.market(ctx, done, total, retry)) }
                    }
                }
                AutoOpener.recordMarket(ctx, r)
            } finally {
                AutoOpener.busy.set(false)
                Notifs.cancelMarket(ctx)
            }
            return Result.success()
        }
        val chained = inputData.getBoolean(KEY_CHAIN, false)
        var openedNow = 0
        if (!AutoOpener.busy.compareAndSet(false, true)) {
            // Relevé des prix ou ouverture visible en cours : on réessaie un peu plus tard (avant 1.5.5,
            // le passage était abandonné, et la chaîne des passages rapprochés s'arrêtait jusqu'à la garde d'1 h).
            if (runAttemptCount < 5) {
                prefs.addLog("[auto] Reporté : une autre tâche de l'appli est en cours.")
                return Result.retry()
            }
            prefs.addLog("[auto] Abandonné : une autre tâche de l'appli est toujours en cours.")
            if (chained && prefs.autoEnabled && prefs.intervalMinutes < 15) enqueueChain(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
            return Result.success()
        }
        try {
            // Notification "en cours" non effaçable pendant tout le passage. Android peut
            // refuser le premier plan depuis l'arrière-plan (sans exemption batterie) :
            // l'ouverture continue alors sans cette notification.
            // Désactivable : sans service de premier plan, le passage tourne comme une tâche
            // WorkManager ordinaire (Android peut alors l'interrompre plus facilement).
            val foreground = prefs.notifRun && try { setForeground(fg(0)); true } catch (_: Exception) { false }
            if (foreground) Notifs.cancelStatus(ctx)

            val report = withContext(Dispatchers.Main) {
                AutoOpener.runHeadless(ctx) { n ->
                    // Mise à jour de la notification du service (même identifiant).
                    if (foreground) runCatching {
                        androidx.core.app.NotificationManagerCompat.from(ctx).notify(Notifs.ID_RUN, Notifs.running(ctx, n))
                    }
                }
            }
            val summary = AutoOpener.record(ctx, report, "auto")

            val opened = report.optInt("opened")
            openedNow = opened
            when {
                opened > 0 -> Notifs.result(ctx, summary.substringBefore(','), summary)
                report.optString("reason") == "login" && !prefs.sessionAlertSent -> {
                    prefs.sessionAlertSent = true
                    Notifs.result(ctx, "Session expirée", "Ouvrez WM Opener et reconnectez-vous pour reprendre l'ouverture automatique.")
                }
            }
        } finally {
            AutoOpener.busy.set(false)
            // Prix des nouvelles cartes : relevé après chaque passage qui a ouvert des paquets.
            if (openedNow > 0 && prefs.marketPrices)
                readMarket(ctx, ExistingWorkPolicy.KEEP)
            // Passage suivant de la chaîne, placé derrière celui-ci.
            if (chained && prefs.autoEnabled && prefs.intervalMinutes < 15) enqueueChain(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
            // Après la programmation du passage suivant : la notification affiche sa bonne heure.
            Notifs.showStatus(ctx)
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "wm_auto_open"
        private const val ONCE = "wm_open_once"
        private const val CHAIN = "wm_auto_chain"
        private const val KEY_CHAIN = "chain"
        private const val KEY_WATCHDOG = "watchdog"
        private const val MARKET = "wm_market"
        private const val KEY_MARKET = "market"
        private const val KEY_FORCE = "force"
        /** Progression du relevé des prix (WorkInfo.progress). */
        const val P_DONE = "done"
        const val P_TOTAL = "total"
        const val P_RETRY = "retry"

        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context, replace: Boolean = false) {
            val prefs = Prefs(context)
            val wm = WorkManager.getInstance(context)
            if (!prefs.autoEnabled) {
                wm.cancelUniqueWork(PERIODIC); wm.cancelUniqueWork(CHAIN); Notifs.cancelStatus(context)
                prefs.nextRunAt = 0L
                return
            }
            val chainMode = prefs.intervalMinutes < 15
            val req = if (chainMode) {
                // Android refuse les tâches périodiques sous 15 min : chaque passage programme le
                // suivant ; une tâche périodique d'1 h sert de garde si la chaîne casse.
                enqueueChain(context, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP)
                PeriodicWorkRequestBuilder<OpenerWorker>(60, TimeUnit.MINUTES)
                    .setInputData(workDataOf(KEY_WATCHDOG to true)).build()
            } else {
                wm.cancelUniqueWork(CHAIN)
                if (replace || prefs.nextRunAt < System.currentTimeMillis()) prefs.nextRunAt = System.currentTimeMillis() + prefs.intervalMinutes * 60_000L
                PeriodicWorkRequestBuilder<OpenerWorker>(prefs.intervalMinutes, TimeUnit.MINUTES)
                    .setConstraints(constraints).build()
            }
            wm.enqueueUniquePeriodicWork(
                PERIODIC,
                if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
            Notifs.showStatus(context)
        }

        /** Passage immédiat ; un second appui pendant l'exécution est ignoré. */
        fun runOnce(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONCE, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<OpenerWorker>().setConstraints(constraints).build()
            )
        }

        fun enqueueChain(context: Context, policy: ExistingWorkPolicy) {
            val prefs = Prefs(context)
            val delay = prefs.intervalMinutes
            // KEEP garde le passage déjà programmé : son heure ne change pas.
            if (policy != ExistingWorkPolicy.KEEP || prefs.nextRunAt < System.currentTimeMillis())
                prefs.nextRunAt = System.currentTimeMillis() + delay * 60_000L
            WorkManager.getInstance(context).enqueueUniqueWork(
                CHAIN, policy,
                OneTimeWorkRequestBuilder<OpenerWorker>()
                    .setInitialDelay(delay, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .setInputData(workDataOf(KEY_CHAIN to true))
                    .build()
            )
        }

        /** Relevé du Marché (lecture seule) dans une tâche à part. */
        fun readMarket(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP, force: Boolean = false) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                MARKET, policy,
                OneTimeWorkRequestBuilder<OpenerWorker>()
                    .setConstraints(constraints)
                    .setInputData(workDataOf(KEY_MARKET to true, KEY_FORCE to force))
                    .setBackoffCriteria(androidx.work.BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                    .build()
            )
        }

        fun marketName() = MARKET
        fun periodicName() = PERIODIC
        fun chainName() = CHAIN
        fun onceName() = ONCE
    }
}
