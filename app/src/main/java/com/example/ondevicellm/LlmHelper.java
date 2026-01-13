package com.example.ondevicellm;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.google.mediapipe.tasks.genai.llminference.LlmInference;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LlmHelper {

    public interface llmCallback {
        void onResult(String text);
        void onError(Exception e);
    }

    private final Context appContext;
    private final ExecutorService executor;
    private final Handler mainHandler;

    private LlmInference llmInference;

    public LlmHelper(Context context) {
        this.appContext = context.getApplicationContext();
        this.executor = Executors.newSingleThreadExecutor();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void init(String modelPath) {
        close(); // close previous one if any

        LlmInference.LlmInferenceOptions options =
                LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(512)
                        .build();

        llmInference = LlmInference.createFromOptions(appContext, options);
    }

    public boolean isReady() {
        return llmInference != null;
    }

    public void generateAsync(final String prompt, final llmCallback callback) {
        if (llmInference == null) {
            callback.onError(new IllegalStateException("LLM not initialized. Select a model first."));
            return;
        }

        executor.submit(new Runnable() {
            @Override
            public void run() {
                try {
                    final String response = llmInference.generateResponse(prompt);

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onResult(response);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onError(e);
                        }
                    });
                }
            }
        });
    }

    public void close() {
        if (llmInference != null) {
            llmInference.close();
            llmInference = null;
        }
    }
}