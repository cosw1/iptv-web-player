package com.cosw1.mastv;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(InternalVlcPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
