package io.github.materacl.luma;

import android.app.Application;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.LocaleList;
import java.util.Locale;

/** One locale for the panel, background services, speech and Live sessions. */
public final class Luma extends Application {
    private static volatile Palette palette=Palette.DARK;
    static Palette palette(){return palette;}
    static void light(Context ctx,boolean enabled){
        ctx.getSharedPreferences("voice",MODE_PRIVATE).edit().putBoolean("light",enabled).apply();
        palette=enabled?Palette.LIGHT:Palette.DARK;
    }
    private static volatile Context localized;
    private static final Locale RU=Locale.forLanguageTag("ru");

    @Override public void onCreate(){
        super.onCreate();
        if(getSharedPreferences("voice",MODE_PRIVATE).getBoolean("light",false))palette=Palette.LIGHT;
        refresh();
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        refresh();
    }
    private void refresh(){
        LocaleList chosen=getSystemService(LocaleManager.class).getApplicationLocales();
        configure(this,!chosen.isEmpty()&&"ru".equals(chosen.get(0).getLanguage()));
    }
    private static void configure(Context app,boolean russian){
        Configuration language=new Configuration();
        language.setLocale(russian?RU:Locale.US);
        localized=app.createConfigurationContext(language);
    }
    static void select(Context context,boolean russian){
        Context app=context.getApplicationContext();
        app.getSystemService(LocaleManager.class).setApplicationLocales(
            LocaleList.forLanguageTags(russian?"ru":"en"));
        configure(app,russian);
    }
    static String tr(int id){return localized.getString(id);}
    static Locale locale(){return localized.getResources().getConfiguration().getLocales().get(0);}
    static boolean russian(){return "ru".equals(locale().getLanguage());}
    static String language(){return russian()?"Русский":"English";}
}
