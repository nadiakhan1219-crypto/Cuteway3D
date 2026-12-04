package com.cutaway.shorts;

import android.app.Activity;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

public class MainActivity extends Activity {
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private Uri videoUri;
    private OutputStream videoOut;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tts = new TextToSpeech(this, status -> ttsReady = status == TextToSpeech.SUCCESS);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { send(id, read(id)); }
            @Override public void onError(String id) { send(id, null); }
        });
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    private File voiceFile(String id) {
        return new File(getCacheDir(), "voice" + id + ".wav");
    }

    private String read(String id) {
        File file = voiceFile(id);
        try (InputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int at = 0;
            while (at < data.length) {
                int n = in.read(data, at, data.length - at);
                if (n < 0) break;
                at += n;
            }
            return Base64.encodeToString(data, Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        } finally {
            file.delete();
        }
    }

    private void send(String id, String data) {
        String value = data == null ? "null" : "'" + data + "'";
        runOnUiThread(() -> web.evaluateJavascript("window.ttsDone('" + id + "'," + value + ")", null));
    }

    private class Bridge {
        @JavascriptInterface
        public void tts(String id, String text, String language) {
            if (!id.matches("[0-9]+")) return;
            if (!ttsReady || tts.setLanguage(Locale.forLanguageTag(language)) < TextToSpeech.LANG_AVAILABLE
                    || tts.synthesizeToFile(text, new Bundle(), voiceFile(id), id) != TextToSpeech.SUCCESS) {
                send(id, null);
            }
        }

        @JavascriptInterface
        public boolean saveStart(String name, String mime) {
            try {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Video.Media.MIME_TYPE, mime);
                values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Cutaway3D");
                videoUri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                videoOut = getContentResolver().openOutputStream(videoUri);
                return videoOut != null;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean saveChunk(String data) {
            try {
                videoOut.write(Base64.decode(data, Base64.DEFAULT));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean saveEnd(boolean ok) {
            try {
                if (videoOut != null) videoOut.close();
                if (!ok && videoUri != null) getContentResolver().delete(videoUri, null, null);
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    @Override
    protected void onDestroy() {
        tts.shutdown();
        web.destroy();
        super.onDestroy();
    }
}
