package com.openjarvis.mobile;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONObject;

public class MainActivity extends BridgeActivity {
    private static final int REQ_RECORD_AUDIO = 4201;
    private static final int REQ_SPEECH_INTENT = 4202;

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private String pendingLang = "";
    private boolean pendingStartAfterPermission = false;
    private String currentUtteranceId = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        initTts();
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().addJavascriptInterface(new VoiceBridge(), "AndroidVoice");
        }
    }

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                Locale defaultLocale = Locale.getDefault();
                int res = tts.setLanguage(defaultLocale);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.US);
                }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        evalJs("window.__ojVoiceOnTtsState && window.__ojVoiceOnTtsState('speaking');");
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        if (utteranceId != null && utteranceId.equals(currentUtteranceId)) {
                            currentUtteranceId = null;
                            evalJs("window.__ojVoiceOnTtsDone && window.__ojVoiceOnTtsDone();");
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {
                        if (utteranceId != null && utteranceId.equals(currentUtteranceId)) {
                            currentUtteranceId = null;
                            evalJs("window.__ojVoiceOnTtsError && window.__ojVoiceOnTtsError('Speech playback failed');");
                        }
                    }
                });
            }
        });
    }

    private void evalJs(final String script) {
        runOnUiThread(() -> {
            if (this.bridge != null) {
                WebView webView = this.bridge.getWebView();
                if (webView != null) {
                    webView.evaluateJavascript(script, null);
                }
            }
        });
    }

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void startListeningInternal(String lang) {
        runOnUiThread(() -> {
            if (!hasAudioPermission()) {
                pendingLang = lang != null ? lang : "";
                pendingStartAfterPermission = true;
                ActivityCompat.requestPermissions(
                        this,
                        new String[] { Manifest.permission.RECORD_AUDIO },
                        REQ_RECORD_AUDIO
                );
                return;
            }

            // Stop any active TTS so Jarvis doesn't listen to itself.
            stopSpeakingInternal();

            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                launchSpeechIntentFallback(lang);
                return;
            }

            destroyRecognizer();
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    isListening = true;
                    evalJs("window.__ojVoiceOnState && window.__ojVoiceOnState('recording');");
                }

                @Override
                public void onBeginningOfSpeech() {}

                @Override
                public void onRmsChanged(float rmsdB) {}

                @Override
                public void onBufferReceived(byte[] buffer) {}

                @Override
                public void onEndOfSpeech() {
                    isListening = false;
                    evalJs("window.__ojVoiceOnState && window.__ojVoiceOnState('transcribing');");
                }

                @Override
                public void onError(int error) {
                    isListening = false;
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        evalJs("window.__ojVoiceOnError && window.__ojVoiceOnError(" + JSONObject.quote("No speech detected. Try again.") + ");");
                    } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        evalJs("window.__ojVoiceOnError && window.__ojVoiceOnError(" + JSONObject.quote("Microphone permission denied.") + ");");
                    } else if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                        evalJs("window.__ojVoiceOnError && window.__ojVoiceOnError(" + JSONObject.quote("Speech recognition network error.") + ");");
                    } else if (error == SpeechRecognizer.ERROR_CLIENT) {
                        // Cancelled by user or stopListening.
                        evalJs("window.__ojVoiceOnResult && window.__ojVoiceOnResult('');");
                    } else {
                        evalJs("window.__ojVoiceOnError && window.__ojVoiceOnError(" + JSONObject.quote("Voice error (" + error + ")") + ");");
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    isListening = false;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String text = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                    evalJs("window.__ojVoiceOnResult && window.__ojVoiceOnResult(" + JSONObject.quote(text) + ");");
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String text = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                    if (!text.isEmpty()) {
                        evalJs("window.__ojVoiceOnPartial && window.__ojVoiceOnPartial(" + JSONObject.quote(text) + ");");
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {}
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            String resolvedLang = (lang != null && !lang.isEmpty()) ? lang : Locale.getDefault().toLanguageTag();
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedLang);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, resolvedLang);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());

            try {
                speechRecognizer.startListening(intent);
            } catch (Exception e) {
                isListening = false;
                launchSpeechIntentFallback(lang);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void launchSpeechIntentFallback(String lang) {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            String resolvedLang = (lang != null && !lang.isEmpty()) ? lang : Locale.getDefault().toLanguageTag();
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedLang);
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to OpenJarvis...");
            startActivityForResult(intent, REQ_SPEECH_INTENT);
            evalJs("window.__ojVoiceOnState && window.__ojVoiceOnState('recording');");
        } catch (Exception e) {
            evalJs("window.__ojVoiceOnError && window.__ojVoiceOnError(" + JSONObject.quote("Speech recognition not available on this device.") + ");");
        }
    }

    private void stopListeningInternal() {
        runOnUiThread(() -> {
            if (speechRecognizer != null && isListening) {
                isListening = false;
                try {
                    speechRecognizer.stopListening();
                } catch (Exception ignored) {}
            }
        });
    }

    private void destroyRecognizer() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    private void speakInternal(String text, String lang) {
        runOnUiThread(() -> {
            if (!ttsReady || tts == null) {
                evalJs("window.__ojVoiceOnTtsError && window.__ojVoiceOnTtsError('Text-to-Speech not ready');");
                return;
            }
            if (text == null || text.trim().isEmpty()) {
                evalJs("window.__ojVoiceOnTtsDone && window.__ojVoiceOnTtsDone();");
                return;
            }
            if (lang != null && !lang.isEmpty()) {
                Locale target = Locale.forLanguageTag(lang);
                int r = tts.isLanguageAvailable(target);
                if (r >= TextToSpeech.LANG_AVAILABLE) {
                    tts.setLanguage(target);
                }
            }
            int maxLen = TextToSpeech.getMaxSpeechInputLength();
            String safeText = text.length() > maxLen ? text.substring(0, maxLen) : text;
            currentUtteranceId = UUID.randomUUID().toString();
            int res = tts.speak(safeText, TextToSpeech.QUEUE_FLUSH, null, currentUtteranceId);
            if (res == TextToSpeech.ERROR) {
                currentUtteranceId = null;
                evalJs("window.__ojVoiceOnTtsError && window.__ojVoiceOnTtsError('Failed to speak reply');");
            }
        });
    }

    private void stopSpeakingInternal() {
        runOnUiThread(() -> {
            currentUtteranceId = null;
            if (tts != null) {
                try {
                    tts.stop();
                } catch (Exception ignored) {}
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted && pendingStartAfterPermission) {
                pendingStartAfterPermission = false;
                startListeningInternal(pendingLang);
            } else {
                pendingStartAfterPermission = false;
                evalJs("window.__ojVoiceOnError && window.__ojVoiceOnError(" + JSONObject.quote("Microphone permission denied.") + ");");
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SPEECH_INTENT) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                String text = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                evalJs("window.__ojVoiceOnResult && window.__ojVoiceOnResult(" + JSONObject.quote(text) + ");");
            } else {
                evalJs("window.__ojVoiceOnResult && window.__ojVoiceOnResult('');");
            }
        }
    }

    @Override
    public void onDestroy() {
        destroyRecognizer();
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {}
            tts = null;
        }
        super.onDestroy();
    }

    private class VoiceBridge {
        @JavascriptInterface
        public boolean isAvailable() {
            return true;
        }

        @JavascriptInterface
        public boolean hasMicPermission() {
            return hasAudioPermission();
        }

        @JavascriptInterface
        public void requestMicPermission() {
            runOnUiThread(() -> {
                if (!hasAudioPermission()) {
                    ActivityCompat.requestPermissions(
                            MainActivity.this,
                            new String[] { Manifest.permission.RECORD_AUDIO },
                            REQ_RECORD_AUDIO
                    );
                }
            });
        }

        @JavascriptInterface
        public void startListening(String lang) {
            startListeningInternal(lang);
        }

        @JavascriptInterface
        public void stopListening() {
            stopListeningInternal();
        }

        @JavascriptInterface
        public void speak(String text, String lang) {
            speakInternal(text, lang);
        }

        @JavascriptInterface
        public void stopSpeaking() {
            stopSpeakingInternal();
        }

        @JavascriptInterface
        public boolean isSpeaking() {
            return tts != null && tts.isSpeaking();
        }
    }
}
