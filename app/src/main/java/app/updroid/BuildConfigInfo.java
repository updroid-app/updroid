package app.updroid;

import android.content.Context;

final class BuildConfigInfo {
    /** "0.51 (51, abc1234)": version, version code and the commit it was built from. */
    static String version(Context c) {
        String name;
        try {
            name = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            name = "?";
        }
        return name + " (" + BuildConfig.VERSION_CODE + ", " + BuildConfig.COMMIT + ")";
    }
}
