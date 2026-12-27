package com.kidlocaltv.core

import kotlin.random.Random

enum class PlaybackMode { SHUFFLE, SERIES }

/**
 * Decides which video plays next. Contains no Android code so it can be unit tested.
 *
 * - Shuffle mode: Down picks another random video from the whole library, and Up goes back to the
 *   video played before. After going back, Down returns the way it came, then picks new ones.
 *   A "shuffle bag" is used so every video is seen once before any repeats.
 * - Series mode: Up/Down move to the previous/next video in the current video's folder,
 *   wrapping around at either end.
 */
class PlaybackNavigator(
    library: VideoLibrary,
    private val random: Random = Random.Default,
) {
    var library: VideoLibrary = library
        private set

    var mode: PlaybackMode = PlaybackMode.SHUFFLE
        private set

    var current: Video? = null
        private set

    private val shuffleBag = ArrayDeque<Video>()

    /**
     * The videos Down plays next in shuffle mode: those Up went back over, then random picks
     * already drawn by [preview].
     */
    private val upcomingRandom = ArrayDeque<Video>()

    /** Ids of the videos left behind, newest last; Up in shuffle mode goes back through them. */
    private val history = ArrayDeque<String>()

    /**
     * The videos the next Up/Down presses will switch to, nearest first, without switching.
     * Used to preload them. Shuffle mode: [ahead] + [behind] videos in all: the one Down plays
     * next, the one Up goes back to (if any), then further picks for Down.
     * Series mode: next episode, previous episode, then further ahead.
     * Never contains the current video or the same video twice.
     */
    fun preview(ahead: Int, behind: Int): List<Video> {
        val out = mutableListOf<Video>()
        when (mode) {
            PlaybackMode.SHUFFLE -> {
                val wanted = ahead + behind
                val previous = previousVideo()
                val picks = if (previous == null) wanted else wanted - 1
                while (upcomingRandom.count { it.id != current?.id && it.id != previous?.id } < picks) {
                    // Keep the preview free of repeats: skip the current and previous videos and those queued.
                    val avoid = upcomingRandom.mapTo(mutableSetOf()) { it.id }
                        .apply { listOfNotNull(current?.id, previous?.id).let(::addAll) }
                    val pick = drawRandom(avoid) ?: break
                    if (pick.id in avoid) break // the library has no other video to offer
                    upcomingRandom.addLast(pick)
                }
                val queued = upcomingRandom.filter { it.id != current?.id }
                out += listOfNotNull(queued.firstOrNull(), previous)
                out += queued.drop(1)
            }
            PlaybackMode.SERIES -> {
                val order = mutableListOf<Int>()
                for (i in 1..maxOf(ahead, behind)) {
                    if (i <= ahead) order += i
                    if (i <= behind) order += -i
                }
                for (offset in order) episodeOffset(offset)?.let { out += it }
            }
        }
        val seen = mutableSetOf(current?.id)
        val distinct = out.filter { seen.add(it.id) }
        return if (mode == PlaybackMode.SHUFFLE) distinct.take(ahead + behind) else distinct
    }

    /** Picks a random video to start with (shuffle mode). */
    fun start(): Video? {
        mode = PlaybackMode.SHUFFLE
        return switchTo(nextRandom())
    }

    /** Resumes a specific video (e.g. after the activity is recreated). */
    fun restore(videoId: String, restoredMode: PlaybackMode): Video? {
        val video = library.find(videoId) ?: return null
        switchTo(video)
        mode = restoredMode
        return video
    }

    /** Up on the remote. Returns the video to switch to, or null if nothing changes. */
    fun up(): Video? = when (mode) {
        PlaybackMode.SHUFFLE -> goBack()
        PlaybackMode.SERIES -> switchTo(episodeOffset(-1))
    }

    /** Down on the remote. Returns the video to switch to, or null if nothing changes. */
    fun down(): Video? = when (mode) {
        PlaybackMode.SHUFFLE -> switchTo(nextRandom())
        PlaybackMode.SERIES -> switchTo(episodeOffset(+1))
    }

    /** Right on the remote: lock onto the current video's folder. Returns true if the mode changed. */
    fun enterSeriesMode(): Boolean {
        if (current == null || mode == PlaybackMode.SERIES) return false
        mode = PlaybackMode.SERIES
        return true
    }

    /** Left on the remote: go back to shuffling the whole library. Returns true if the mode changed. */
    fun enterShuffleMode(): Boolean {
        if (mode == PlaybackMode.SHUFFLE) return false
        mode = PlaybackMode.SHUFFLE
        return true
    }

    /** Called when the current video plays to the end. Series mode continues with the next episode. */
    fun onVideoEnded(): Video? = when (mode) {
        PlaybackMode.SHUFFLE -> switchTo(nextRandom())
        PlaybackMode.SERIES -> switchTo(episodeOffset(+1) ?: current)
    }

    /** Called when the current video can't be played; always moves on to something else. */
    fun skipBroken(): Video? {
        // A video that can't be played is not one to go back to.
        history.removeAll { it == current?.id }
        val next = when (mode) {
            PlaybackMode.SHUFFLE -> nextRandom()
            PlaybackMode.SERIES -> episodeOffset(+1) ?: nextRandom()
        }
        return switchTo(next, remember = false)
    }

    /** Swap in a freshly scanned library, keeping the current video if it still exists. */
    fun updateLibrary(newLibrary: VideoLibrary) {
        library = newLibrary
        shuffleBag.clear()
        upcomingRandom.clear()
        history.removeAll { newLibrary.find(it) == null }
        current = current?.let { newLibrary.find(it.id) }
        if (current == null) mode = PlaybackMode.SHUFFLE
    }

    /** Position of the current video within its folder, as (1-based index, count). */
    fun episodeInfo(): Pair<Int, Int>? {
        val video = current ?: return null
        val episodes = library.episodesOf(video.folder)
        val index = episodes.indexOfFirst { it.id == video.id }
        return if (index < 0) null else (index + 1) to episodes.size
    }

    private fun switchTo(video: Video?, remember: Boolean = true): Video? {
        if (video == null) return null
        val left = current?.id
        if (remember && left != null && left != video.id && left != history.lastOrNull()) {
            history.addLast(left)
            if (history.size > HISTORY_SIZE) history.removeFirst()
        }
        current = video
        return video
    }

    /** The video Up goes back to in shuffle mode. */
    private fun previousVideo(): Video? =
        history.lastOrNull { it != current?.id }?.let(library::find)

    /** Up in shuffle mode: back to the previous video; the one being left is what Down plays next. */
    private fun goBack(): Video? {
        val previous = previousVideo() ?: return null
        while (history.removeLast() != previous.id) Unit // drops entries equal to the current video
        current?.let { left ->
            upcomingRandom.removeAll { it.id == left.id }
            upcomingRandom.addFirst(left)
        }
        return switchTo(previous, remember = false)
    }

    private fun episodeOffset(offset: Int): Video? {
        val video = current ?: return null
        val episodes = library.episodesOf(video.folder)
        if (episodes.size < 2) return null
        val index = episodes.indexOfFirst { it.id == video.id }
        if (index < 0) return null
        val target = (index + offset).mod(episodes.size)
        return episodes[target]
    }

    private fun nextRandom(): Video? {
        // Picks shown by preview() come first, so a preloaded video is what actually plays next.
        while (upcomingRandom.isNotEmpty()) {
            val next = upcomingRandom.removeFirst()
            if (next.id != current?.id) return next
        }
        return drawRandom(setOfNotNull(current?.id))
    }

    /**
     * Draws the next video from the shuffle bag, skipping ids in [avoid] (the video playing now,
     * and videos already queued by [preview]) when the library has anything else.
     */
    private fun drawRandom(avoid: Set<String>): Video? {
        val all = library.videos
        if (all.isEmpty()) return null
        if (all.size == 1) return all[0]
        if (shuffleBag.isEmpty()) shuffleBag.addAll(all.shuffled(random))
        // Look through the bag once for a video that is not avoided; skipped ones go to the back.
        repeat(shuffleBag.size) {
            val candidate = shuffleBag.removeFirst()
            if (candidate.id !in avoid) return candidate
            shuffleBag.addLast(candidate)
        }
        // Everything left in this bag is avoided: start a fresh bag and try once more.
        shuffleBag.addAll(all.shuffled(random))
        repeat(shuffleBag.size) {
            val candidate = shuffleBag.removeFirst()
            if (candidate.id !in avoid) return candidate
            shuffleBag.addLast(candidate)
        }
        return shuffleBag.removeFirst()
    }

    private companion object {
        const val HISTORY_SIZE = 50
    }
}
