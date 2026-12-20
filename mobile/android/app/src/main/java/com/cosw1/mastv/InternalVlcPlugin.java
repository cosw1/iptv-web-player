package com.cosw1.mastv;
import android.content.Intent;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "InternalVlc")
public class InternalVlcPlugin extends Plugin {
    @PluginMethod
    public void play(PluginCall call) {
        String url = call.getString("url");
        if (url == null) { call.reject("URL requerida"); return; }
        Intent i = new Intent(getContext(), VlcPlayerActivity.class);
        i.putExtra("url", url);
        getActivity().startActivity(i);
        call.resolve();
    }
}
