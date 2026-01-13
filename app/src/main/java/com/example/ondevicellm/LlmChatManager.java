package com.example.ondevicellm;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.WorkerThread;
import com.google.mediapipe.framework.image.BitmapImageBuilder;

import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession;
import com.google.mediapipe.tasks.genai.llminference.GraphOptions;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Java chat helper based on the Medium article's LlmMinimalExample / LlmChatModelHelper.
 * - Holds one LlmInference + LlmInferenceSession
 * - Session keeps conversation history automatically
 */
public class LlmChatManager {

    public interface ChatCallback {
        @MainThread
        void onTokenChunk(String chunk, boolean done);

        @MainThread
        void onError(Exception e);
    }

    private final Context appContext;
    private final ExecutorService executor;
    private final Handler mainHandler;

    private LlmInference llmInference;
    private LlmInferenceSession session;

    private int maxTokens = 512;
    private int topK = 40;
    private float topP = 0.95f;
    private float temperature = 0.8f;
    private boolean supportImages = false;

    public LlmChatManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.executor = Executors.newSingleThreadExecutor();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    /**
     * Configure generation hyperparameters if you want presets (chat / code / summarize).
     */
    public void setGenerationParams(int maxTokens, int topK, float topP, float temperature) {
        this.maxTokens = maxTokens;
        this.topK = topK;
        this.topP = topP;
        this.temperature = temperature;
    }

    public boolean isReady() {
        return llmInference != null && session != null;
    }

    /**
     * Initialize engine + session (like initialize() in article).
     * Call this after the user selects a model.
     */
    public void init(String modelPath) {
        cleanup(); // close previous if any

        // 1. LlmInference options – mirrors article: setModelPath, setMaxTokens, backend, images.:contentReference[oaicite:5]{index=5}
        LlmInference.LlmInferenceOptions options =
                LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(maxTokens)
                        .setPreferredBackend(LlmInference.Backend.CPU) // try GPU first
                        .setMaxNumImages(supportImages ? 1 : 0)
                        .build();

        llmInference = LlmInference.createFromOptions(appContext, options);

        // 2. Session options – topK, topP, temperature, optional vision support.
        LlmInferenceSession.LlmInferenceSessionOptions sessionOptions =
                LlmInferenceSession.LlmInferenceSessionOptions.builder()
                        .setTopK(topK)
                        .setTopP(topP)
                        .setTemperature(temperature)
                        .setGraphOptions(
                                GraphOptions.builder()
                                        .setEnableVisionModality(supportImages)
                                        .build()
                        )
                        .build();

        session = LlmInferenceSession.createFromOptions(llmInference, sessionOptions);
    }

    /**
     * Adds a user message to the session and generates model response.
     * We use synchronous generateResponse() but run it off the UI thread.
     * This preserves chat history in the session automatically.
     */
    public void sendMessage(final String userMessage, final ChatCallback callback) {
        if (session == null) {
            callback.onError(new IllegalStateException("Model not initialized. Select a model first."));
            return;
        }

        try {
            // Add this turn into the conversation context
            session.addQueryChunk(userMessage);

            // Streaming response: MediaPipe handles threading internally
            session.generateResponseAsync((partialResult, done) -> {
                // Ensure UI-safe callbacks on main thread
                mainHandler.post(() -> {
                    callback.onTokenChunk(partialResult, done);
                });
            });

        } catch (Exception e) {
            mainHandler.post(() -> callback.onError(e));
        }
    }

    /**
     * Reset conversation history: close session and create a fresh one with same engine + params.
     */
    public void resetConversation() {
        if (llmInference == null) return;

        if (session != null) {
            session.close();
        }

        LlmInferenceSession.LlmInferenceSessionOptions sessionOptions =
                LlmInferenceSession.LlmInferenceSessionOptions.builder()
                        .setTopK(topK)
                        .setTopP(topP)
                        .setTemperature(temperature)
                        .setGraphOptions(
                                GraphOptions.builder()
                                        .setEnableVisionModality(supportImages)
                                        .build()
                        )
                        .build();

        session = LlmInferenceSession.createFromOptions(llmInference, sessionOptions);
    }

    public void addImage(Bitmap bitmap) {
        if (session == null) return;
        session.addImage(new BitmapImageBuilder(bitmap).build());
    }


    public void cleanup() {
        if (session != null) {
            session.close();
            session = null;
        }
        if (llmInference != null) {
            llmInference.close();
            llmInference = null;
        }
    }

    public void destroy() {
        cleanup();
        executor.shutdownNow();
    }
}
