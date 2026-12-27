/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

// Modified from src/com/android/tv/InputSessionManager.java (resetByRecording,
// reset and retune). Adapted pending retune to one delayed MediaPlayer recovery.
package fi.rembo.etvinput;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.tv.TvInputManager;
import android.media.tv.TvTrackInfo;
import android.widget.TextView;
import android.view.Gravity;
import java.util.ArrayList;
import java.util.List;
import android.media.tv.TvInputService;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import java.io.IOException;

public final class EtvService extends TvInputService {
    @Override public Session onCreateSession(String inputId) {
        return Channel.input(this).equals(inputId) ? new Live(this) : null;
    }

    private static final class Live extends Session {
        private final Context context;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private Surface surface;
        private MediaPlayer current;
        private String source;
        private boolean buffering, prepared, rendered, released, retried, pendingRetune;
        private TextView captions;
        private boolean captionEnabled;
        private float volume = 1f;
        private final Runnable timeout = () -> fail(true);
        private final Runnable retune = () -> {
            if (pendingRetune) {
                pendingRetune = false;
                prepare();
            }
        };

        Live(Context context) {
            super(context);
            this.context = context;
        }

        @Override public boolean onTune(Uri uri) {
            if (released) return false;
            discard();
            retried = false;
            source = null;
            try {
                source = Channel.source(context, uri);
            } catch (RuntimeException unavailable) {
                // Leave the previous tune stopped.
            }
            if (source == null) {
                fail(false);
                return false;
            }
            prepare();
            return true;
        }

        private boolean usable() {
            return !released && source != null && surface != null && surface.isValid();
        }

        @Override public boolean onSetSurface(Surface next) {
            if (released) return false;
            boolean valid = next == null || next.isValid();
            if (valid && next == surface) return true;
            discard();
            surface = valid ? next : null;
            if (source != null) prepare();
            return valid;
        }

        private void prepare() {
            notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING);
            if (!usable()) return;
            try {
                MediaPlayer player = new MediaPlayer();
                current = player;
                player.setOnPreparedListener(p -> {
                    if (p != current) return;
                    if (!usable()) {
                        fail(false);
                        return;
                    }
                    try {
                        p.setVolume(volume, volume);
                        p.start();
                        prepared = true;
                        publishTracks(p);
                    } catch (RuntimeException error) {
                        fail(true);
                    }
                });
                player.setOnTimedTextListener((p, text) -> {
                    if (p == current && captions != null && captionEnabled)
                        captions.setText(text == null ? null : text.getText());
                });
                player.setOnInfoListener((p, info, extra) -> {
                    if (p != current) return true;
                    if (!usable()) {
                        fail(false);
                    } else if (info == MediaPlayer.MEDIA_INFO_METADATA_UPDATE && prepared) {
                        publishTracks(p);
                    } else if (info == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                        notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING);
                        if (rendered && !buffering) handler.postDelayed(timeout, 15000);
                        buffering = true;
                    } else if (info == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
                            || (rendered && info == MediaPlayer.MEDIA_INFO_BUFFERING_END)) {
                        buffering = false;
                        // Some HLS streams expose their tracks only after decoding starts.
                        if (!rendered) publishTracks(p);
                        rendered = true;
                        handler.removeCallbacks(timeout);
                        notifyVideoAvailable();
                    }
                    return true;
                });
                player.setOnCompletionListener(p -> {
                    if (p == current) fail(true);
                });
                player.setOnErrorListener((p, what, extra) -> {
                    if (p == current) fail(extra != MediaPlayer.MEDIA_ERROR_UNSUPPORTED
                            && extra != MediaPlayer.MEDIA_ERROR_MALFORMED);
                    return true;
                });
                player.setSurface(surface);
                player.setDataSource(source);
                handler.postDelayed(timeout, 15000);
                player.prepareAsync();
            } catch (IOException | RuntimeException error) {
                fail(true);
            }
        }

        @Override public void onSetStreamVolume(float value) {
            volume = value;
            if (!prepared) return;
            try {
                current.setVolume(value, value);
            } catch (RuntimeException error) {
                fail(false);
            }
        }

        private void fail(boolean recoverable) {
            discard();
            if (source != null && !usable()) {
                surface = null;
                notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING);
            } else if (recoverable && !retried && usable()) {
                retried = pendingRetune = true;
                notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING);
                handler.postDelayed(retune, 1500);
            } else {
                source = null;
                notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN);
            }
        }

        private void discard() {
            pendingRetune = false;
            handler.removeCallbacks(retune);
            handler.removeCallbacks(timeout);
            MediaPlayer old = current;
            current = null;
            buffering = prepared = rendered = false;
            if (captions != null) captions.setText(null);
            if (old != null) old.release();
        }

        @Override public void onRelease() {
            released = true;
            source = null;
            surface = null;
            discard();
        }

        private static int type(MediaPlayer.TrackInfo track) {
            switch (track.getTrackType()) {
                case MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO: return TvTrackInfo.TYPE_AUDIO;
                case MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT: return TvTrackInfo.TYPE_SUBTITLE;
                default: return -1;
            }
        }

        private void publishTracks(MediaPlayer player) {
            try {
                List<TvTrackInfo> tracks = new ArrayList<>();
                MediaPlayer.TrackInfo[] list = player.getTrackInfo();
                for (int i = 0; i < list.length; i++) {
                    int type = type(list[i]);
                    if (type < 0) continue;
                    tracks.add(new TvTrackInfo.Builder(type, Integer.toString(i))
                            .setLanguage(list[i].getLanguage()).build());
                }
                notifyTracksChanged(tracks);
                int audio = player.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO);
                if (audio >= 0) notifyTrackSelected(TvTrackInfo.TYPE_AUDIO, Integer.toString(audio));
            } catch (RuntimeException unavailable) {
                // Optional track metadata must not interrupt a working stream.
            }
        }

        @Override public boolean onSelectTrack(int type, String id) {
            if (!prepared || current == null) return false;
            try {
                if (id == null && type == TvTrackInfo.TYPE_SUBTITLE) {
                    int old = current.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT);
                    if (old >= 0) current.deselectTrack(old);
                    if (captions != null) captions.setText(null);
                } else {
                    int i = Integer.parseInt(id);
                    MediaPlayer.TrackInfo[] list = current.getTrackInfo();
                    if (i < 0 || i >= list.length || type < 0 || type(list[i]) != type) return false;
                    current.selectTrack(i);
                }
                notifyTrackSelected(type, id);
                return true;
            } catch (RuntimeException unavailable) {
                return false;
            }
        }

        @Override public TextView onCreateOverlayView() {
            captions = new TextView(context);
            captions.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            captions.setPadding(16, 0, 16, 48);
            captions.setTextColor(0xffffffff);
            captions.setShadowLayer(5, 1, 2, 0xff000000);
            captions.setTextSize(22);
            return captions;
        }

        @Override public void onSetCaptionEnabled(boolean enabled) {
            captionEnabled = enabled;
            if (!enabled && captions != null) captions.setText(null);
            setOverlayViewEnabled(enabled);
        }
    }
}
