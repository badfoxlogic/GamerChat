package com.rokkystudio.okgamerchat

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import net.qiujuer.lame.Lame
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Записывает речь с микрофона и кодирует PCM в MP3.
 *
 * @param outputDirectory Каталог для временного MP3-файла.
 * @param onFinished Вызывается после завершения кодирования; при отмене записи callback не вызывается.
 * @param onLevel Вызывается с нормализованной амплитудой каждого полученного аудиоблока.
 */
class VoiceRecorder(
    private val outputDirectory: File,
    private val onFinished: (File?) -> Unit,
    private val onLevel: (Float) -> Unit = {}
) {

    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    private val recording = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)

    /**
     * Возвращает признак активной записи с микрофона.
     */
    val isRecording: Boolean
        get() = recording.get()

    /**
     * Запускает AudioRecord и поток кодирования MP3.
     */
    fun start() {
        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        require(minBufferSize > 0) {
            "AudioRecord не поддерживает выбранный формат записи"
        }

        val bufferSize = maxOf(minBufferSize * 2, SAMPLE_RATE * CHANNELS)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        check(record.state == AudioRecord.STATE_INITIALIZED) {
            record.release()
            "Не удалось инициализировать микрофон"
        }

        outputDirectory.mkdirs()

        val outputFile = File(
            outputDirectory,
            "voice-" + System.currentTimeMillis() + ".mp3"
        )

        val lame = Lame(
            SAMPLE_RATE,
            CHANNELS,
            OUTPUT_SAMPLE_RATE,
            BITRATE,
            QUALITY
        )

        audioRecord = record
        cancelled.set(false)
        recording.set(true)
        record.startRecording()

        worker = Thread({
            encodeRecording(record, lame, outputFile)
        }, "OKGamerVoiceRecorder").apply {
            start()
        }
    }

    /**
     * Завершает захват PCM и запускает финализацию MP3-файла.
     */
    fun stop() {
        if (!recording.getAndSet(false)) {
            return
        }

        stopAudioRecord()
    }

    /**
     * Отменяет запись и удаляет временный файл после завершения потока.
     */
    fun cancel() {
        cancelled.set(true)

        if (recording.getAndSet(false)) {
            stopAudioRecord()
        }
    }

    /**
     * Кодирует PCM в MP3, передаёт уровни амплитуды и закрывает ресурсы записи.
     *
     * Буфер кодирования рассчитан на полный блок входных сэмплов.
     */
    private fun encodeRecording(
        record: AudioRecord,
        lame: Lame,
        outputFile: File
    ) {
        var result: File? = null

        try {
            FileOutputStream(outputFile).use { output ->
                val pcmBuffer = ShortArray(PCM_BUFFER_SAMPLES)
                val mp3BufferSize = PCM_BUFFER_SAMPLES / CHANNELS * 5 / 4 +
                    MP3_BUFFER_PADDING_BYTES
                val mp3Buffer = ByteArray(mp3BufferSize)

                while (recording.get() && outputFile.length() < MAX_FILE_SIZE_BYTES) {
                    val readSamples = record.read(
                        pcmBuffer,
                        0,
                        pcmBuffer.size
                    )

                    if (readSamples == AudioRecord.ERROR_INVALID_OPERATION ||
                        readSamples == AudioRecord.ERROR_BAD_VALUE
                    ) {
                        if (!recording.get()) {
                            break
                        }

                        throw IllegalStateException("Ошибка чтения аудиобуфера")
                    }

                    if (readSamples > 0) {
                        var sumSquares = 0.0

                        for (index in 0 until readSamples) {
                            val sample = pcmBuffer[index].toDouble()
                            sumSquares += sample * sample
                        }

                        onLevel(
                            (kotlin.math.sqrt(sumSquares / readSamples) / Short.MAX_VALUE)
                                .toFloat()
                                .coerceIn(0f, 1f)
                        )

                        val samplesPerChannel = readSamples / CHANNELS

                        if (samplesPerChannel == 0) {
                            continue
                        }

                        val encodedBytes = lame.encodeInterleaved(
                            pcmBuffer,
                            samplesPerChannel,
                            mp3Buffer
                        )

                        if (encodedBytes < 0) {
                            throw IllegalStateException(
                                "Ошибка кодирования MP3: $encodedBytes"
                            )
                        }

                        if (encodedBytes > 0) {
                            output.write(mp3Buffer, 0, encodedBytes)
                        }
                    }
                }

                val flushedBytes = lame.flush(mp3Buffer)

                if (flushedBytes < 0) {
                    throw IllegalStateException(
                        "Ошибка завершения кодирования MP3: $flushedBytes"
                    )
                }

                if (flushedBytes > 0) {
                    output.write(mp3Buffer, 0, flushedBytes)
                }

                output.flush()
            }

            if (!cancelled.get() && outputFile.isFile && outputFile.length() > 0L) {
                result = outputFile
            }
        } catch (exception: Exception) {
            Log.e(TAG, "Ошибка кодирования голосовой записи", exception)
            result = null
        } finally {
            recording.set(false)

            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (exception: IllegalStateException) {
                // The recording device can already be stopped by stop().
            }

            record.release()
            lame.close()

            if (result == null) {
                outputFile.delete()
            }

            if (!cancelled.get()) {
                onFinished(result)
            }
        }
    }

    /**
     * Останавливает устройство захвата, чтобы разблокировать чтение PCM.
     */
    private fun stopAudioRecord() {
        try {
            audioRecord?.let { record ->
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            }
        } catch (exception: IllegalStateException) {
            // AudioRecord may finish between the state check and stop().
        }
    }

    private companion object {
        const val TAG = "VoiceRecorder"
        const val MP3_BUFFER_PADDING_BYTES = 7200
        const val SAMPLE_RATE = 44100
        const val OUTPUT_SAMPLE_RATE = 22050
        const val CHANNELS = 2
        const val BITRATE = 64
        const val QUALITY = 5
        const val PCM_BUFFER_SAMPLES = 4096
        const val MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L
    }
}
