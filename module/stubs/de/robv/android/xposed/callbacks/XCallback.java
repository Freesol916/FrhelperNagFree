package de.robv.android.xposed.callbacks;

/** 编译期桩代码（compileOnly）。 */
public abstract class XCallback {

    public static class Param {
        public Param() {
        }

        public Object getObjectExtra(String key) {
            return null;
        }

        public void setObjectExtra(String key, Object o) {
        }
    }
}
