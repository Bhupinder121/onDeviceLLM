package com.example.ondevicellm;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInference.LlmInferenceOptions;
import com.google.mediapipe.tasks.genai.llminference.ProgressListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.noties.markwon.Markwon;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    private RecyclerView recyclerViewChat;
    private EditText editTextMessage;
    private Button buttonSend;
    private Button buttonSelectModel;
    private ChatAdapter chatAdapter;
    private List<ChatMessage> messageList;

    private ActivityResultLauncher<Intent> modelFilePickerLauncher;
    private String selectedModelPath;
    private LlmInference llmInference;
    private ExecutorService backgroundExecutor;
    private Markwon markwon;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate");
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        backgroundExecutor = Executors.newSingleThreadExecutor();
        markwon = Markwon.create(this);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets types = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(types.left, types.top, types.right, types.bottom);
            return insets;
        });

        recyclerViewChat = findViewById(R.id.recyclerViewChat);
        editTextMessage = findViewById(R.id.editTextMessage);
        buttonSend = findViewById(R.id.buttonSend);
        buttonSelectModel = findViewById(R.id.buttonSelectModel);

        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList, markwon);

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        recyclerViewChat.setLayoutManager(layoutManager);
        recyclerViewChat.setAdapter(chatAdapter);

        modelFilePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            Log.d(TAG, "Model file selected: " + uri.toString());
                            selectedModelPath = copyFileToCache(uri);
                            if(selectedModelPath != null) {
                                initializeLlmInference(selectedModelPath);
                            }
                        }
                    }
                });

        buttonSelectModel.setOnClickListener(v -> {
            Log.d(TAG, "Select model button clicked");
            openFilePicker();
        });

        buttonSend.setOnClickListener(v -> {
            Log.d(TAG, "Send button clicked");
            sendMessage();
        });
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        modelFilePickerLauncher.launch(intent);
    }

    private void initializeLlmInference(String modelPath) {
        Log.d(TAG, "Initializing LlmInference with model: " + modelPath);
//        backgroundExecutor.execute(() -> {
//            try {
//                LlmInferenceOptions.Builder optionsBuilder = LlmInferenceOptions.builder()
//                        .setModelPath(modelPath);
//
//                LlmInferenceOptions taskOptions = optionsBuilder.build();
//
//                if (llmInference != null) {
//                    llmInference.close();
//                }
//                llmInference = LlmInference.createFromOptions(this, taskOptions);
//                llmSession = llmInference.createSession();
//                runOnUiThread(() -> {
//                    Toast.makeText(this, "Model and session initialized successfully", Toast.LENGTH_SHORT).show();
//                    Log.d(TAG, "Model and session initialized successfully");
//                });
//            } catch (Exception e) {
//                Log.e(TAG, "Failed to initialize LlmInference", e);
//                runOnUiThread(() -> Toast.makeText(this, "Error initializing model: " + e.getMessage(), Toast.LENGTH_LONG).show());
//            }
//        });
    }

    private void sendMessage() {
        String messageText = editTextMessage.getText().toString().trim();
        if (!messageText.isEmpty()) {
            ChatMessage userMessage = new ChatMessage(messageText, true);
            messageList.add(userMessage);
            chatAdapter.notifyItemInserted(messageList.size() - 1);
            recyclerViewChat.scrollToPosition(messageList.size() - 1);
            editTextMessage.setText("");

            setUiState(false);
            generateModelResponse(messageText);
        } else {
            Log.d(TAG, "Send button clicked with empty message");
        }
    }

    private void generateModelResponse(String userInput) {
//        if (llmSession == null) {
//            addBotMessage("Please select and initialize a model first.");
//            setUiState(true);
//            return;
//        }

        addBotMessage(""); // Add an empty message for the streaming response

        backgroundExecutor.execute(() -> {
            try {
                Log.d(TAG, "Sending prompt to session: " + userInput);

//                llmSession.predictAsync(userInput, new ProgressListener<String>() {
//                    @Override
//                    public void run(String partialResult, boolean done) {
//                        Log.d(TAG, "Partial result from session: " + partialResult);
//                        runOnUiThread(() -> {
//                            ChatMessage lastMessage = messageList.get(messageList.size() - 1);
//                            lastMessage.setMessage(lastMessage.getMessage() + partialResult);
//                            chatAdapter.notifyItemChanged(messageList.size() - 1);
//
//                            if (done) {
//                                Log.d(TAG, "Session generation is done");
//                                setUiState(true);
//                            }
//                        });
//                    }
//                });
            } catch (Exception e) {
                Log.e(TAG, "Error calling session.predictAsync", e);
                runOnUiThread(() -> {
                    ChatMessage lastMessage = messageList.get(messageList.size() - 1);
                    lastMessage.setMessage("An error occurred while using the session: " + e.getMessage());
                    chatAdapter.notifyItemChanged(messageList.size() - 1);
                    setUiState(true);
                });
            }
        });
    }

    private void addBotMessage(String message) {
        ChatMessage botMessage = new ChatMessage(message, false);
        messageList.add(botMessage);
        chatAdapter.notifyItemInserted(messageList.size() - 1);
        recyclerViewChat.scrollToPosition(messageList.size() - 1);
    }

    private void setUiState(boolean enabled) {
        buttonSend.setEnabled(enabled);
        editTextMessage.setEnabled(enabled);
        buttonSelectModel.setEnabled(enabled);
    }

    private String copyFileToCache(Uri uri) {
        String fileName = getFileName(uri);
        if (fileName == null) {
            Log.e(TAG, "Could not get file name from URI: " + uri);
            return null;
        }

        File cacheDir = getCacheDir();
        File outputFile = new File(cacheDir, fileName);
        Log.d(TAG, "Copying file to: " + outputFile.getAbsolutePath());
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             OutputStream outputStream = new FileOutputStream(outputFile)) {
            byte[] buffer = new byte[1024];
            int length;
            while ((length = inputStream.read(buffer)) > 0) {
                outputStream.write(buffer, 0, length);
            }
            Log.d(TAG, "File copied successfully.");
            return outputFile.getAbsolutePath();
        } catch (Exception e) {
            Log.e(TAG, "Failed to copy file to cache", e);
            runOnUiThread(() -> Toast.makeText(this, "Error: Could not copy model file.", Toast.LENGTH_SHORT).show());
            return null;
        }
    }

    private String getFileName(Uri uri) {
        String result = null;
        if (uri.getScheme() != null && uri.getScheme().equals("content")) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) {
                        result = cursor.getString(index);
                    }
                }
            }
        } else {
            result = uri.getPath();
            if (result != null) {
                int cut = result.lastIndexOf('/');
                if (cut != -1) {
                    result = result.substring(cut + 1);
                }
            }
        }
        Log.d(TAG, "Got file name: " + result + " for URI: " + uri);
        return result;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "onDestroy");
        if (llmInference != null) {
            Log.d(TAG, "Closing LlmInference");
            llmInference.close();
        }
        if (backgroundExecutor != null) {
            Log.d(TAG, "Shutting down background executor");
            backgroundExecutor.shutdown();
        }
    }
}
