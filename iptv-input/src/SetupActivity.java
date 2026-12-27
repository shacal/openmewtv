package fi.rembo.etvinput;

import android.app.Activity;
import android.media.tv.TvInputInfo;
import android.os.Bundle;

public final class SetupActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String requested = getIntent().getStringExtra(TvInputInfo.EXTRA_INPUT_ID);
        boolean ok = Channel.input(this).equals(requested) && Channel.initialize(this);
        setResult(ok ? RESULT_OK : RESULT_CANCELED);
        finish();
    }
}
