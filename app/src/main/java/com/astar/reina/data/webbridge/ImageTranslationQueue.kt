package com.astar.reina.data.webbridge

import com.astar.reina.data.image.ImageFetcher
import com.astar.reina.domain.TranslateImageUseCase
import com.astar.reina.domain.model.ImageOutcome
import com.astar.reina.domain.model.OcrScript
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.PriorityQueue

/**
 * Cola de imágenes por traducir, compartida por todas las pestañas ([Job.owner] = id de pestaña):
 * primero la pestaña activa y, dentro de ella, lo más cercano al viewport. 1–2 trabajadores
 * (el OCR es lo más costoso en batería). Al cambiar de página se descarta lo pendiente de esa pestaña.
 */
class ImageTranslationQueue(
    private val scope: CoroutineScope,
    private val fetcher: ImageFetcher,
    private val translateImage: TranslateImageUseCase,
    private val targetLang: String,
    /** Motor para el texto de las imágenes (nube solo si el usuario lo activó). */
    private val mode: () -> com.astar.reina.domain.model.EngineMode = { com.astar.reina.domain.model.EngineMode.LOCAL },
    workers: Int = 2,
    /** Imágenes en cola o procesándose de una pestaña. */
    private val onBusyChanged: (owner: Long, count: Int) -> Unit,
) {
    class Job(
        val owner: Long,
        val generation: Int,
        val id: Int,
        val src: String,
        val referer: String?,
        val pageLang: String?,
        val distance: Int,
        /** Imágenes pegadas por arriba y por abajo (globos cortados entre dos imágenes). */
        val above: String? = null,
        val below: String? = null,
        val reply: (ImageOutcome) -> Unit,
    ) {
        internal var seq = 0L
    }

    private val lock = Any()
    private var active = Long.MIN_VALUE
    private var pending = newHeap()
    private val signal = Channel<Unit>(Channel.UNLIMITED)
    private val generations = HashMap<Long, Int>()
    private val running = HashMap<Long, Int>()
    private var seq = 0L

    init {
        repeat(workers) { scope.launch { work() } }
    }

    private fun newHeap() = PriorityQueue<Job>(
        compareBy<Job>({ if (it.owner == active) 0 else 1 }, { it.distance }, { it.seq })
    )

    /** La pestaña visible pasa al frente de la cola. */
    fun setActive(owner: Long) {
        synchronized(lock) {
            if (owner == active) return
            active = owner
            val jobs = pending.toList()
            pending = newHeap().apply { addAll(jobs) }
        }
    }

    /** Nueva página en [owner]: descarta sus trabajos pendientes. */
    fun newPage(owner: Long): Int {
        val generation = synchronized(lock) {
            pending.removeAll { it.owner == owner }
            ((generations[owner] ?: 0) + 1).also { generations[owner] = it }
        }
        notifyBusy(owner)
        return generation
    }

    /** Pestaña cerrada: olvida sus trabajos. */
    fun removeOwner(owner: Long) {
        synchronized(lock) {
            pending.removeAll { it.owner == owner }
            generations.remove(owner)
        }
    }

    fun submit(job: Job) {
        synchronized(lock) {
            if (job.generation != generations[job.owner]) return
            job.seq = seq++
            pending += job
        }
        notifyBusy(job.owner)
        signal.trySend(Unit)
    }

    private suspend fun work() {
        for (ignored in signal) {
            val job = synchronized(lock) {
                pending.poll()?.also { running[it.owner] = (running[it.owner] ?: 0) + 1 }
            } ?: continue
            notifyBusy(job.owner)
            val outcome = try {
                process(job)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImageOutcome.Failed(e)
            } finally {
                synchronized(lock) {
                    val left = (running[job.owner] ?: 1) - 1
                    if (left <= 0) running.remove(job.owner) else running[job.owner] = left
                }
            }
            val current = synchronized(lock) { job.generation == generations[job.owner] }
            if (current) job.reply(outcome)
            notifyBusy(job.owner)
        }
    }

    private suspend fun process(job: Job): ImageOutcome {
        val bytes = fetcher.fetch(job.src, job.referer) ?: return ImageOutcome.Failed(null)
        // Coreano (o idioma desconocido) → reconocedor coreano, que también lee alfabeto latino.
        val script = if (job.pageLang == null || job.pageLang == "ko") OcrScript.KOREAN else OcrScript.LATIN
        val above = job.above?.let { fetcher.fetch(it, job.referer) }
        val below = job.below?.let { fetcher.fetch(it, job.referer) }
        return withContext(Dispatchers.Default) {
            translateImage(bytes, targetLang, job.pageLang, script, mode(), above, below)
        }
    }

    private fun notifyBusy(owner: Long) {
        val count = synchronized(lock) { pending.count { it.owner == owner } + (running[owner] ?: 0) }
        scope.launch { onBusyChanged(owner, count) }
    }
}
