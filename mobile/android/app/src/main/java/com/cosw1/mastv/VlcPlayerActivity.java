package com.cosw1.mastv;
import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.FrameLayout;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;
import java.util.ArrayList;

public class VlcPlayerActivity extends Activity {
    private LibVLC libVLC;
    private MediaPlayer mediaPlayer;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        VLCVideoLayout layout = new VLCVideoLayout(this);
        root.addView(layout, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        ArrayList<String> opts = new ArrayList<>();
        opts.add("--network-caching=2000");
        opts.add("--http-reconnect");
        opts.add(":http-user-agent=IPTVSmartersPlayer/1.0");
        libVLC = new LibVLC(this, opts);
        mediaPlayer = new MediaPlayer(libVLC);
        mediaPlayer.attachViews(layout, null, false, false);
        String url = getIntent().getStringExtra("url");
        if (url != null) {
            Media m = new Media(libVLC, Uri.parse(url));
            m.setHWDecoderEnabled(true, true);
            mediaPlayer.setMedia(m);
            m.release();
            mediaPlayer.play();
        }
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mediaPlayer != null) { mediaPlayer.stop(); mediaPlayer.detachViews(); mediaPlayer.release(); }
        if (libVLC != null) libVLC.release();
    }
}
