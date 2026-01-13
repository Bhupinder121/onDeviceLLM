package com.example.ondevicellm;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.example.ondevicellm.LlmChatManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import io.noties.markwon.Markwon;

public class LLMInference extends AppCompatActivity {

    private Button selectModelButton, btnGenerateJoke, btnSimpleExample, btnImageQA, btnReset, btnPickImage;
    private TextView modelStatusTextView;
    private ScrollView chatScrollView;
    private LinearLayout chatContainer;
    private EditText promptEditText;
    private Button sendButton;

    private LlmChatManager chatManager;
    private String currentModelPath;
    private Markwon markwon;

    // Pick model and pick image launchers
    private ActivityResultLauncher<String> modelPickerLauncher;
    private ActivityResultLauncher<String> imagePickerLauncher;
    private Uri pickedImageUri = null; // used for Image QA

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_llm_inference);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout), (v, insets) -> {
            Insets types = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(types.left, types.top, types.right, types.bottom);
            return insets;
        });

        // UI refs
        selectModelButton = findViewById(R.id.selectModelButton);
        btnGenerateJoke = findViewById(R.id.btn_generate_joke);
        btnSimpleExample = findViewById(R.id.btn_simple_example);
        btnImageQA = findViewById(R.id.btn_image_qa);
        btnReset = findViewById(R.id.btn_reset);
        btnPickImage = findViewById(R.id.btn_pick_image);

        modelStatusTextView = findViewById(R.id.modelStatusTextView);
        chatScrollView = findViewById(R.id.chatScrollView);
        chatContainer = findViewById(R.id.chatContainer);
        promptEditText = findViewById(R.id.promptEditText);
        sendButton = findViewById(R.id.sendButton);

        // Markdown renderer
        markwon = Markwon.create(this);

        // Chat manager
        chatManager = new LlmChatManager(this);
        chatManager.setGenerationParams(512, 40, 0.95f, 0.8f);

        // Model picker
        modelPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        handleModelUri(uri);
                    }
                }
        );

        // Image picker for multimodal example
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        pickedImageUri = uri;
                        addSystemMessage("Image selected for next prompt.");
                    }
                }
        );

        selectModelButton.setOnClickListener(v -> modelPickerLauncher.launch("*/*"));

        btnPickImage.setOnClickListener(v -> imagePickerLauncher.launch("image/*"));

        // Example buttons mapped to article examples
        btnGenerateJoke.setOnClickListener(v -> {
            promptEditText.setText("Tell me a short, funny joke.");
            // use small maxTokens for short output
            chatManager.setGenerationParams(128, 40, 0.95f, 0.7f);
        });

        btnSimpleExample.setOnClickListener(v -> {
            // The "Simple LLM App" example: short explain
            promptEditText.setText("Explain what an on-device LLM is in one sentence.");
            chatManager.setGenerationParams(128, 40, 0.95f, 0.7f);
        });

        btnImageQA.setOnClickListener(v -> {
            // Image QA preset: instruct user to pick image first if not selected
            if (pickedImageUri == null) {
                addSystemMessage("Please pick an image using 📷 first.");
            } else {
                promptEditText.setText("Describe the image and answer: What do you see?");
                chatManager.setGenerationParams(256, 40, 0.95f, 0.7f);
            }
        });

        btnReset.setOnClickListener(v -> {
            chatManager.resetConversation();
            chatContainer.removeAllViews();
            addSystemMessage("Conversation reset. Model remains loaded.");
        });

        // Send button: handle streaming updates and image if provided (multimodal)
        sendButton.setOnClickListener(v -> {
            String userText = promptEditText.getText().toString().trim();
            if (userText.isEmpty()) return;
            if (!chatManager.isReady()) {
                addSystemMessage("Please select a model first.");
                return;
            }

            // Add user bubble
            addUserMessage(userText);
            promptEditText.setText("");

            // Create assistant bubble and a buffer to accumulate chunks
            final TextView assistantView = addAssistantMessage("");
            final StringBuilder responseBuffer = new StringBuilder();

            sendButton.setEnabled(false);

            // If an image is selected and user used Image QA preset, add it to the session
            if (pickedImageUri != null) {
                // read bitmap and add image to session (we'll add simple helper in LlmChatManager)
                try {
                    // convert uri -> Bitmap or MediaPipe image and call chatManager.addImageUri(...)
                    // For brevity we add a helper call (implement addImageUri in LlmChatManager if using BitmapImageBuilder)
                    Bitmap bmp = MediaStore.Images.Media.getBitmap(getContentResolver(), pickedImageUri);
                    chatManager.addImage(bmp); // implement addImage(Bitmap) in LlmChatManager per article example
                    // after sending once, clear selected image
                    pickedImageUri = null;
                } catch (Exception ex) {
                    addSystemMessage("Failed to attach image: " + ex.getMessage());
                }
            }

            // Send user message (streaming)
            chatManager.sendMessage(userText, new LlmChatManager.ChatCallback() {
                @Override
                public void onTokenChunk(String chunk, boolean done) {
                    // Append the streamed chunk and re-render as Markdown
                    responseBuffer.append(chunk);
                    markwon.setMarkdown(assistantView, responseBuffer.toString());

                    if (done) {
                        sendButton.setEnabled(true);
                        scrollToBottom();
                    }
                }

                @Override
                public void onError(Exception e) {
                    assistantView.setText("Error: " + e.getMessage());
                    sendButton.setEnabled(true);
                    scrollToBottom();
                }
            });
        });
    }

    // --- Model file copy utility ---
    private void handleModelUri(Uri uri) {
        try {
            ContentResolver resolver = getContentResolver();
            String fileName = queryFileName(uri);
            if (fileName == null) fileName = "selected_model.task";
            File dest = new File(getFilesDir(), fileName);

            try (InputStream in = resolver.openInputStream(uri);
                 OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
            }

            currentModelPath = dest.getAbsolutePath();
            modelStatusTextView.setText("Model: " + currentModelPath);
            chatManager.init(currentModelPath);
            addSystemMessage("Model loaded. Ready.");
        } catch (Exception e) {
            addSystemMessage("Model load failed: " + e.getMessage());
        }
    }

    private String queryFileName(Uri uri) {
        String name = null;
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = cursor.getString(idx);
            }
        } catch (Exception ignored) {}
        if (name == null) {
            String path = uri.getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                if (slash >= 0) name = path.substring(slash + 1);
            }
        }
        return name;
    }

    // --- Chat UI helpers ---
    private void addSystemMessage(String text) {
        TextView tv = createMessageTextView(text);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) tv.getLayoutParams();
        params.gravity = Gravity.CENTER_HORIZONTAL;
        tv.setLayoutParams(params);
        tv.setBackgroundColor(0xFFECEFF1);
        tv.setTextSize(12f);
        tv.setPadding(16, 8, 16, 8);
        chatContainer.addView(tv);
        scrollToBottom();
    }

    private void addUserMessage(String text) {
        TextView tv = createMessageTextView(text);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) tv.getLayoutParams();
        params.gravity = Gravity.END;
        tv.setLayoutParams(params);
        tv.setBackgroundResource(R.drawable.bg_user_bubble);
        chatContainer.addView(tv);
        scrollToBottom();
    }

    private TextView addAssistantMessage(String text) {
        TextView tv = createMessageTextView(text);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) tv.getLayoutParams();
        params.gravity = Gravity.START;
        tv.setLayoutParams(params);
        tv.setBackgroundResource(R.drawable.bg_assistant_bubble);
        chatContainer.addView(tv);
        scrollToBottom();
        return tv;
    }

    private TextView createMessageTextView(String text) {
        TextView tv = new TextView(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(12, 6, 12, 6);
        tv.setLayoutParams(params);
        tv.setPadding(18, 12, 18, 12);
        tv.setTextSize(15f);
        tv.setText(text);
        return tv;
    }

    private void scrollToBottom() {
        chatScrollView.post(() -> chatScrollView.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (chatManager != null) chatManager.destroy();
    }
}
