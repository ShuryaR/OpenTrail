#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "whisper.h"

#define UNUSED(x) (void)(x)
#define JNI_FN(name) JNICALL Java_com_example_whisper_WhisperNative_##name

static char *copy_path(JNIEnv *env, jstring path) {
    const char *chars = (*env)->GetStringUTFChars(env, path, NULL);
    char *copy = strdup(chars);
    (*env)->ReleaseStringUTFChars(env, path, chars);
    return copy;
}

JNIEXPORT jlong JNI_FN(openModel)(JNIEnv *env, jobject thiz, jstring path) {
    UNUSED(thiz);
    char *file = copy_path(env, path);
    struct whisper_context *ctx = whisper_init_from_file_with_params(file, whisper_context_default_params());
    free(file);
    return (jlong) ctx;
}

JNIEXPORT void JNI_FN(closeModel)(JNIEnv *env, jobject thiz, jlong ptr) {
    UNUSED(env);
    UNUSED(thiz);
    whisper_free((struct whisper_context *) ptr);
}

static struct whisper_full_params params_for(int threads, int audio_ctx, jsize samples) {
    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.n_threads = threads;
    // The fine-tuned model writes Tanglish speech out only with the English token.
    params.language = "en";
    // Callers feed short chunks; carrying text between chunks makes Whisper loop.
    params.no_context = true;
    params.single_segment = true;
    // The model was fine-tuned without timestamp tokens; asking for them loses speaker turns.
    params.no_timestamps = true;
    params.suppress_blank = true;
    // Shrinking the encoder window to the chunk is the biggest saving on a phone. 0 = full window.
    params.audio_ctx = audio_ctx;
    // Loops on noisy audio would trigger up to five slower re-decodes that loop too. Cap the length
    // instead; Kotlin removes the repeats.
    const float seconds = (float) samples / WHISPER_SAMPLE_RATE;
    params.max_tokens = (int) (seconds * 10.0f) + 16;
    params.temperature_inc = 0.0f;
    params.suppress_nst = true;
    // Lets <|startoflm|>, which the model emits when the speaker changes, through to segment_text.
    params.tdrz_enable = true;
    return params;
}

// All text as UTF-8 bytes with '\n' at each speaker turn. Bytes, not a jstring: output cut off in the
// middle of a character is invalid UTF-8, which NewStringUTF aborts the app on.
static jbyteArray collect_text(JNIEnv *env, struct whisper_context *ctx) {
    const whisper_token eot = whisper_token_eot(ctx);
    const whisper_token turn = whisper_token_solm(ctx);
    size_t cap = 1024, len = 0;
    char *buf = malloc(cap);
    const int segments = whisper_full_n_segments(ctx);
    for (int s = 0; s < segments; s++) {
        const int tokens = whisper_full_n_tokens(ctx, s);
        for (int i = 0; i < tokens; i++) {
            const whisper_token id = whisper_full_get_token_id(ctx, s, i);
            const char *piece = id == turn ? "\n" : (id < eot ? whisper_token_to_str(ctx, id) : "");
            const size_t add = strlen(piece);
            while (len + add > cap) {
                cap *= 2;
                buf = realloc(buf, cap);
            }
            memcpy(buf + len, piece, add);
            len += add;
        }
    }
    jbyteArray out = (*env)->NewByteArray(env, (jsize) len);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, (jsize) len, (const jbyte *) buf);
    free(buf);
    return out;
}

// Returns NULL when whisper.cpp fails.
JNIEXPORT jbyteArray JNI_FN(transcribe)(
        JNIEnv *env, jobject thiz, jlong ptr, jint threads, jfloatArray audio, jint audio_ctx) {
    UNUSED(thiz);
    struct whisper_context *ctx = (struct whisper_context *) ptr;
    const jsize n = (*env)->GetArrayLength(env, audio);
    jfloat *samples = (*env)->GetFloatArrayElements(env, audio, NULL);
    const int failed = whisper_full(ctx, params_for(threads, audio_ctx, n), samples, n);
    (*env)->ReleaseFloatArrayElements(env, audio, samples, JNI_ABORT);
    return failed ? NULL : collect_text(env, ctx);
}

// --- Voice activity detection (Silero, via whisper.cpp) ---

JNIEXPORT jlong JNI_FN(openVad)(JNIEnv *env, jobject thiz, jstring path, jint threads) {
    UNUSED(thiz);
    char *file = copy_path(env, path);
    struct whisper_vad_context_params params = whisper_vad_default_context_params();
    params.n_threads = threads;
    params.use_gpu = false;
    struct whisper_vad_context *vad = whisper_vad_init_from_file_with_params(file, params);
    free(file);
    return (jlong) vad;
}

JNIEXPORT void JNI_FN(closeVad)(JNIEnv *env, jobject thiz, jlong ptr) {
    UNUSED(env);
    UNUSED(thiz);
    whisper_vad_free((struct whisper_vad_context *) ptr);
}

// Speech regions as [start0, end0, start1, end1, ...] in seconds; NULL when detection fails.
JNIEXPORT jfloatArray JNI_FN(speechRegions)(
        JNIEnv *env, jobject thiz, jlong ptr, jfloatArray audio, jfloat max_speech_seconds) {
    UNUSED(thiz);
    struct whisper_vad_params params = whisper_vad_default_params();
    params.min_silence_duration_ms = 300;
    params.max_speech_duration_s = max_speech_seconds;
    params.speech_pad_ms = 100;

    const jsize n_samples = (*env)->GetArrayLength(env, audio);
    jfloat *samples = (*env)->GetFloatArrayElements(env, audio, NULL);
    struct whisper_vad_segments *segments =
        whisper_vad_segments_from_samples((struct whisper_vad_context *) ptr, params, samples, n_samples);
    (*env)->ReleaseFloatArrayElements(env, audio, samples, JNI_ABORT);
    if (!segments) return NULL;

    const int n = whisper_vad_segments_n_segments(segments);
    jfloatArray out = (*env)->NewFloatArray(env, n * 2);
    for (int i = 0; out && i < n; i++) {
        // whisper.cpp reports centiseconds.
        const jfloat pair[2] = {
            whisper_vad_segments_get_segment_t0(segments, i) / 100.0f,
            whisper_vad_segments_get_segment_t1(segments, i) / 100.0f,
        };
        (*env)->SetFloatArrayRegion(env, out, i * 2, 2, pair);
    }
    whisper_vad_free_segments(segments);
    return out;
}
