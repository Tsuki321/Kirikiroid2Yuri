package org.tvp.kirikiri2;

import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.storage.StorageManager;
import android.preference.PreferenceManager;
import android.provider.BaseColumns;
import android.provider.MediaStore;
import android.util.AttributeSet;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.documentfile.provider.DocumentFile;

import org.cocos2dx.lib.Cocos2dxActivity;
import org.cocos2dx.lib.Cocos2dxGLSurfaceView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Utility class for handling the media store.
 */
@SuppressWarnings("ALL")
abstract class MediaStoreUtil {
    public static Uri getUriFromFile(final String path,Context context) {
        ContentResolver resolver = context.getContentResolver();
        Cursor filecursor = resolver.query(MediaStore.Files.getContentUri("external"),
                new String[] { BaseColumns._ID }, MediaStore.MediaColumns.DATA + " = ?",
                new String[] { path }, MediaStore.MediaColumns.DATE_ADDED + " desc");
        filecursor.moveToFirst();

        if (filecursor.isAfterLast()) {
            filecursor.close();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DATA, path);
            return resolver.insert(MediaStore.Files.getContentUri("external"), values);
        }
        else {
            int imageId = filecursor.getInt(filecursor.getColumnIndex(BaseColumns._ID));
            Uri uri = MediaStore.Files.getContentUri("external").buildUpon().appendPath(
                    Integer.toString(imageId)).build();
            filecursor.close();
            return uri;
        }
    }

    public static void addFileToMediaStore(final String path, Context context) {
        Intent mediaScanIntent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE);
        File file = new File(path);
        Uri contentUri = Uri.fromFile(file);
        mediaScanIntent.setData(contentUri);
        context.sendBroadcast(mediaScanIntent);
    }

}

/* This is a fake invisible editor view that receives the input and defines the
 * pan&scan region
 */
class DummyEdit extends View implements View.OnKeyListener {
    InputConnection ic;

    public DummyEdit(Context context) {
        super(context);
        setFocusableInTouchMode(true);
        setFocusable(true);
        setOnKeyListener(this);
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public boolean onKey(View v, int keyCode, KeyEvent event) {
        return KR2Activity.dispatchGameKey(event);
    }
        
    //
    @Override
    public boolean onKeyPreIme (int keyCode, KeyEvent event) {
        // As seen on StackOverflow: http://stackoverflow.com/questions/7634346/keyboard-hide-event
        // FIXME: Discussion at http://bugzilla.libsdl.org/show_bug.cgi?id=1639
        // FIXME: This is not a 100% effective solution to the problem of detecting if the keyboard is showing or not
        // FIXME: A more effective solution would be to change our Layout from AbsoluteLayout to Relative or Linear
        // FIXME: And determine the keyboard presence doing this: http://stackoverflow.com/questions/2150078/how-to-check-visibility-of-software-keyboard-in-android
        // FIXME: An even more effective way would be if Android provided this out of the box, but where would the fun be in that :)
        if (event.getAction()==KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_BACK) {
            if (KR2Activity.mTextEdit != null && KR2Activity.mTextEdit.getVisibility() == View.VISIBLE) {
            	KR2Activity.hideTextInput();
            	//KR2Activity.nativeKeyboardFocusLost();
            }
        }
        return super.onKeyPreIme(keyCode, event);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        ic = new SDLInputConnection(this, true);

        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | 33554432 /* API 11: EditorInfo.IME_FLAG_NO_FULLSCREEN */;

        return ic;
    }
}

class SDLInputConnection extends BaseInputConnection {

    public SDLInputConnection(View targetView, boolean fullEditor) {
        super(targetView, fullEditor);

    }

    @Override
    public boolean sendKeyEvent(KeyEvent event) {
        return KR2Activity.dispatchGameKey(event) || super.sendKeyEvent(event);
    }

    @Override
    public boolean commitText(CharSequence text, int newCursorPosition) {

    	KR2Activity.nativeCommitText(text.toString(), newCursorPosition);

        return super.commitText(text, newCursorPosition);
    }

    @Override
    public boolean setComposingText(CharSequence text, int newCursorPosition) {

        //nativeSetComposingText(text.toString(), newCursorPosition);

        return super.setComposingText(text, newCursorPosition);
    }

    //public native void nativeSetComposingText(String text, int newCursorPosition);

    @Override
    public boolean deleteSurroundingText(int beforeLength, int afterLength) {       
        // Workaround to capture backspace key. Ref: http://stackoverflow.com/questions/14560344/android-backspace-in-webview-baseinputconnection
        if (beforeLength == 1 && afterLength == 0) {
            // backspace
            return sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                && sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
        }

        return super.deleteSurroundingText(beforeLength, afterLength);
    }
}

@SuppressWarnings("ALL")
public class KR2Activity extends Cocos2dxActivity implements ActivityCompat.OnRequestPermissionsResultCallback {

    public static final int RC_WRITE_EXTERNAL = 1;
    public static final int RC_PHONE_STATE = 2;

	static ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
	static ActivityManager mAcitivityManager = null;
	static Debug.MemoryInfo mDbgMemoryInfo = new Debug.MemoryInfo();
	public static void updateMemoryInfo() {
		if(mAcitivityManager == null) {
			mAcitivityManager =(ActivityManager)sInstance.getSystemService(Activity.ACTIVITY_SERVICE);
		}
		mAcitivityManager.getMemoryInfo(memoryInfo);
		Debug.getMemoryInfo(mDbgMemoryInfo);
	}
	
	public static long getAvailMemory() {
		return memoryInfo.availMem;
	}

	public static long getUsedMemory() {
		return mDbgMemoryInfo.getTotalPss(); // in kB
	}

    private static void requestPhoneState() {
        // Permission has not been granted and must be requested.
        if (ActivityCompat.shouldShowRequestPermissionRationale(sInstance,
                Manifest.permission.READ_PHONE_STATE)) {
            // Provide an additional rationale to the user if the permission was not granted
            // and the user would benefit from additional context for the use of the permission.
            // Display a SnackBar with cda button to request the missing permission.
            ActivityCompat.requestPermissions(sInstance,
                    new String[]{Manifest.permission.READ_PHONE_STATE},
                    RC_PHONE_STATE);

        } else {
            // Request the permission. The result will be received in onRequestPermissionResult().
            ActivityCompat.requestPermissions(sInstance,
                    new String[]{Manifest.permission.READ_PHONE_STATE}, RC_PHONE_STATE);
        }
    }

    private static void requestExternalWrite() {
        // Permission has not been granted and must be requested.
        if (ActivityCompat.shouldShowRequestPermissionRationale(sInstance,
                Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            // Provide an additional rationale to the user if the permission was not granted
            // and the user would benefit from additional context for the use of the permission.
            // Display a SnackBar with cda button to request the missing permission.
            ActivityCompat.requestPermissions(sInstance,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    RC_WRITE_EXTERNAL);

        } else {
            // Request the permission. The result will be received in onRequestPermissionResult().
            ActivityCompat.requestPermissions(sInstance,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, RC_WRITE_EXTERNAL);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        switch (requestCode) {
            case RC_PHONE_STATE:
                Log.d("Krkr2", "onRequestPermissionsResult: PHONE STATE");
                break;
            case RC_WRITE_EXTERNAL:
                Log.d("Krkr2", "onRequestPermissionsResult: WRITE EXTERNAL");
                break;
        }
    }


    static public String getDeviceId() { // ## fix android.permission.READ_PRIVILEGED_PHONE_STATE
		return "";
	}

	static public KR2Activity sInstance;
	private GameControls gameControls;
	private volatile String startupPreferenceReport = "Game preferences have not been loaded yet.";

	public static void reportStartupPreferences(String report, String summary) {
		KR2Activity activity = sInstance;
		if (activity == null) return;
		activity.startupPreferenceReport = report;
		activity.runOnUiThread(() -> {
			if (!activity.isFinishing()) android.widget.Toast.makeText(activity, summary, android.widget.Toast.LENGTH_LONG).show();
		});
	}

	void showGamePreferences() {
		AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Game preferences")
				.setMessage(startupPreferenceReport).setPositiveButton("OK", null).show();
		android.widget.TextView message = dialog.findViewById(android.R.id.message);
		if (message != null) message.setTextIsSelectable(true);
	}
	static public KR2Activity GetInstance() {return sInstance;}

    private static boolean isUnderDirectory(String path, File directory) throws IOException {
        if (directory == null) return false;
        String root = directory.getCanonicalPath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    static boolean needsLegacyStoragePermissionForStartup(Context context, String path) {
        if (path == null || path.length() == 0) return true;
        try {
            if (path.startsWith("file:")) {
                Uri uri = Uri.parse(path);
                String authority = uri.getAuthority();
                if (authority != null && authority.length() != 0 && !authority.equals(".")) return true;
                path = uri.getPath();
                if (path == null) return true;
            }
            String canonical = new File(path).getCanonicalPath();
            // Document mounts use their explicit URI grants; app directories
            // are accessible without broad external-storage permissions.
            if (canonical.equals("/documents") || canonical.startsWith("/documents/")) return false;
            if (isUnderDirectory(canonical, new File(context.getApplicationInfo().dataDir))) return false;
            for (File directory : context.getExternalFilesDirs(null))
                if (isUnderDirectory(canonical, directory)) return false;
            for (File directory : context.getExternalCacheDirs())
                if (isUnderDirectory(canonical, directory)) return false;
        } catch (IOException | IllegalArgumentException e) {
            Log.w("Krkr2", "Cannot classify startup storage", e);
        }
        return true;
    }

    @Override
    protected void onLoadNativeLibraries() {
        super.onLoadNativeLibraries();
        // Cocos calls this hook before creating its renderer and GL thread.
        // Publish the intent now so the first frame cannot consume empty or
        // partially written native launch arguments.
        Intent launchIntent = getIntent();
        nativeSetStartupArgs(launchIntent == null ? null : launchIntent.getStringExtra("startupPath"),
                launchIntent == null ? null : launchIntent.getStringArrayExtra("args"));
    }
    
	private static void deleteRecursively(File target) {
		if (target == null || !target.exists()) return;
		File[] children = target.listFiles();
		if (children != null) {
			for (File child : children) {
				deleteRecursively(child);
			}
		}
		target.delete();
	}

	private static void copyBundledPatchTree(AssetManager am, String assetPath, File outPath) throws IOException {
		String[] children = am.list(assetPath);
		if (children != null && children.length > 0) {
			if (!outPath.exists() && !outPath.mkdirs()) {
				throw new IOException("Failed to create directory: " + outPath);
			}
			for (String child : children) {
				copyBundledPatchTree(am, assetPath + "/" + child, new File(outPath, child));
			}
			return;
		}
		File parent = outPath.getParentFile();
		if (parent != null && !parent.exists() && !parent.mkdirs()) {
			throw new IOException("Failed to create directory: " + parent);
		}
		try (InputStream in = am.open(assetPath);
			 OutputStream out = new FileOutputStream(outPath)) {
			byte[] buf = new byte[16384];
			int n;
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
			}
		}
	}

	private static void extractBundledPatchesIfNeeded(Context ctx) {
		try {
			AssetManager am = ctx.getAssets();
			String[] rootEntries = am.list("bundled_patches");
			if (rootEntries == null || rootEntries.length == 0) return;
			PackageInfo info = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
			long ver = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
			String stamp = info.lastUpdateTime + ":" + ver;
			File outDir = new File(ctx.getFilesDir(), "bundled_patches");
			File stampFile = new File(outDir, ".stamp");
			if (stampFile.isFile()) {
				try (FileInputStream fis = new FileInputStream(stampFile)) {
					byte[] raw = new byte[(int) Math.min(stampFile.length(), 256)];
					int read = fis.read(raw);
					if (read > 0 && stamp.equals(new String(raw, 0, read, "UTF-8"))) {
						return;
					}
				} catch (IOException ignored) {
				}
			}
			deleteRecursively(outDir);
			copyBundledPatchTree(am, "bundled_patches", outDir);
			try (FileOutputStream fos = new FileOutputStream(stampFile)) {
				fos.write(stamp.getBytes("UTF-8"));
			}
		} catch (Exception e) {
			Log.w("KR2Activity", "Failed to extract bundled_patches", e);
		}
	}

	@Override
	public void onCreate(Bundle savedInstanceState) {
		sInstance = this;
		Sp = PreferenceManager.getDefaultSharedPreferences(this);
		extractBundledPatchesIfNeeded(this);
		super.onCreate(savedInstanceState);
		if (isFinishing() || getGLSurfaceView() == null) return;
		gameControls = new GameControls(this, mFrameLayout);
		recordLibraryLaunch(getIntent());
	
		Intent launchIntent = getIntent();
		boolean needsLegacyStorage = needsLegacyStoragePermissionForStartup(this,
				launchIntent == null ? null : launchIntent.getStringExtra("startupPath"));
		if (needsLegacyStorage && Build.VERSION.SDK_INT>=Build.VERSION_CODES.LOLLIPOP) {
			for(String path : getExtSdCardPaths(this)) {
		        if (!isWritableNormalOrSaf(path)) {
		            guideDialogForLEXA(path);
		        }
			}
		}
		
		if (needsLegacyStorage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
            requestExternalWrite();
        }
		initDump(this.getFilesDir().getAbsolutePath() + "/dump");
	}
	
	@Override
	public void onDestroy() {
		if (gameControls != null) gameControls.destroy();
		super.onDestroy();
		System.exit(0);
	}

	@Override protected void onResume() {
		super.onResume();
		if (gameControls != null) gameControls.resume();
	}

	@Override protected void onPause() {
		if (gameControls != null) gameControls.pause();
		super.onPause();
	}

	static boolean dispatchGameKey(KeyEvent event) {
		return sInstance != null && sInstance.gameControls != null && sInstance.gameControls.input().onKey(event);
	}

	@Override public boolean dispatchKeyEvent(KeyEvent event) {
		// Real Android editors (including dialogs) own their text and shortcuts.
		if (!(getCurrentFocus() instanceof EditText) && gameControls != null) {
			if ((event.getKeyCode() == KeyEvent.KEYCODE_BACK || event.getKeyCode() == KeyEvent.KEYCODE_MENU)
					&& GameInput.nativeIsActive() && (mTextEdit == null || mTextEdit.getVisibility() != View.VISIBLE)) {
				if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) gameControls.showPanel();
				return true;
			}
			if (dispatchGameKey(event)) return true;
		}
		return super.dispatchKeyEvent(event);
	}

	@Override public void onBackPressed() {
		if (gameControls == null || !gameControls.showPanel()) super.onBackPressed();
	}

	@Override protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		String nextPath = intent.getStringExtra("startupPath");
		String currentPath = getIntent().getStringExtra("startupPath");
		boolean openBrowser = intent.getBooleanExtra("open_browser", false);
		if (!openBrowser && (nextPath == null || nextPath.equals(currentPath))) {
			recordLibraryLaunch(intent);
			return;
		}
		if (gameControls != null) gameControls.release();
		new AlertDialog.Builder(new android.view.ContextThemeWrapper(this, com.yuri.kirikiri2.R.style.LibraryTheme))
			.setTitle(openBrowser ? "Open the file browser?" : "Switch to another game?")
			.setMessage("A game is already running. Save from its menu first; switching games closes it and loses unsaved progress.")
			.setNegativeButton("Keep playing", null)
			.setPositiveButton("Switch game", (dialog, which) -> {
				Intent library = new Intent(this, com.yuri.kirikiri2.LibraryActivity.class);
				library.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
				library.putExtra("pending_game", openBrowser ? "" : nextPath);
				library.putExtra("pending_entry", intent.getStringExtra("library_entry_id"));
				library.putExtra("exiting_engine", android.os.Process.myPid());
				startActivity(library);
				finishAndRemoveTask();
			}).show();
	}

	private void recordLibraryLaunch(Intent intent) {
		String entry = intent.getStringExtra("library_entry_id");
		if (entry != null) sendBroadcast(new Intent(this, com.yuri.kirikiri2.LibraryHistoryReceiver.class)
			.putExtra("library_entry_id", entry));
	}
	
	@Override
	public void onLowMemory() {
		nativeOnLowMemory();
	}
	
	static class DialogMessage
	{
		public final String Title;
		public final String Text;
		public final String[] Buttons;
		public EditText TextEditor = null;

		public DialogMessage(final String title, final String text, final String[] buttons)
		{
			this.Title = title;
			this.Text = text;
			this.Buttons = buttons;
		}
		
		void onButtonClick(int n) {
			if(TextEditor != null) {
				onMessageBoxText(TextEditor.getText().toString());
			}
        	onMessageBoxOK(n);
		}
		
		public AlertDialog.Builder CreateBuilder() {
		/*	TextView showText = new TextView(sInstance);
			showText.setText(Text);
			if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.HONEYCOMB)
				showText.setTextIsSelectable(true);*/
			AlertDialog.Builder builder = new AlertDialog.Builder(sInstance).
                setTitle(Title).
                setMessage(Text).
                //setView(showText).
				setCancelable(false);
			if(Buttons.length >= 1) {
                builder = builder.setPositiveButton(Buttons[0], new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                    	onButtonClick(0);
                    }
                });
			}
			if(Buttons.length >= 2) {
                builder = builder.setNeutralButton(Buttons[1], new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                    	onButtonClick(1);
                    }
                });
    		}
			if(Buttons.length >= 3) {
                builder = builder.setNegativeButton(Buttons[2], new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                    	onButtonClick(2);
                    }
                });
    		}
			return builder;
		}
		
		public void ShowMessageBox()
		{
			CreateBuilder().create().show();
		}
		
		public void ShowInputBox(final String text) {
			AlertDialog.Builder builder = CreateBuilder();
			TextEditor = new EditText(sInstance);  
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
			                     LinearLayout.LayoutParams.MATCH_PARENT,
			                     LinearLayout.LayoutParams.MATCH_PARENT);
			TextEditor.setLayoutParams(lp);
			TextEditor.setText(text);
			builder.setView(TextEditor);
			AlertDialog ad = builder.create(); 
			ad.show();
			TextEditor.requestFocus();
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.showSoftInput(TextEditor, 0);
		}
	}

    protected static View mTextEdit = null;
    SharedPreferences Sp;
	
	static Handler msgHandler = new Handler(Looper.getMainLooper()) {
		@Override
		public void handleMessage(Message msg) {
			sInstance.handleMessage(msg);
		}
	};
	
	public void handleMessage(Message msg) {
		
	}
	
	static public void ShowMessageBox(final String title, final String text, final String[] Buttons) {
		final DialogMessage message = new DialogMessage(title, text, Buttons);
		msgHandler.post(new Runnable() {
			@Override
			public void run() {
				message.ShowMessageBox();
			}
		});
	}
	
	static public void ShowInputBox(final String title, final String prompt, final String text, final String[] Buttons) {
		final DialogMessage message = new DialogMessage(title, prompt, Buttons);
		msgHandler.post(new Runnable() {
			@Override
			public void run() {
				message.ShowInputBox(text);
			}
		});
	}
	
    static class ShowTextInputTask implements Runnable {
        /*
         * This is used to regulate the pan&scan method to have some offset from
         * the bottom edge of the input region and the top edge of an input
         * method (soft keyboard)
         */
        static final int HEIGHT_PADDING = 15;

        public int x, y, w, h;

        public ShowTextInputTask(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

		@Override
        public void run() {
			FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(w, h + HEIGHT_PADDING);
			params.leftMargin = x;
			params.topMargin = y;

            if (mTextEdit == null) {
                mTextEdit = new DummyEdit(getContext());

                sInstance.mFrameLayout.addView(mTextEdit, params);
            } else {
                mTextEdit.setLayoutParams(params);
            }

            mTextEdit.setVisibility(View.VISIBLE);
            mTextEdit.requestFocus();

            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.showSoftInput(mTextEdit, 0);
        }
    }
    
	static public void showTextInput(int x, int y, int w, int h) {
		msgHandler.post(new ShowTextInputTask(x, y, w, h));
	}
	static public void hideTextInput() {
		msgHandler.post(new Runnable() {
			@Override
			public void run() {
		        if (mTextEdit != null) {
		            mTextEdit.setVisibility(View.GONE);
		            InputMethodManager imm = (InputMethodManager) sInstance.getSystemService(Context.INPUT_METHOD_SERVICE);
		            imm.hideSoftInputFromWindow(mTextEdit.getWindowToken(), 0);
		        }
			}
		});
	}
	
	static private native void onMessageBoxOK(int nButton);
	static private native void onMessageBoxText(String text);
	static private native void onNativeExit();
	static public native void onNativeInit();
	static public native void onBannerSizeChanged(int w, int h);
	static private native void initDump(String path);
	static private native void nativeOnLowMemory();
	
	static public void MessageController(int what, int arg1, int arg2) {
        Message msg = msgHandler.obtainMessage();
        msg.what = what;
        msg.arg1 = arg1;
        msg.arg2 = arg2;
		msgHandler.sendMessage(msg);
	}
	
	static public String GetVersion() {
		String verstr = null;
		try {
			verstr = sInstance.getPackageManager().getPackageInfo(sInstance.getPackageName(), 0).versionName;
		} catch (NameNotFoundException e1) {
		}
		return verstr;
	}
	
	StorageManager mStorageManager = null;
    Method mMethodGetPaths = null;
    Method mGetVolumeState = null;
    
    public String[] getStoragePath() {
    	String[] ret = new String[0];
    	if(mStorageManager == null) {
        	mStorageManager = (StorageManager)getSystemService(STORAGE_SERVICE);
            try {
                mMethodGetPaths = StorageManager.class.getMethod("getVolumePaths");
                mGetVolumeState = StorageManager.class.getMethod("getVolumeState", String.class);
            } catch (NoSuchMethodException e) {
                e.printStackTrace();
            }
    	}
    	if(mMethodGetPaths != null) {
            try {
            	ret = (String[])mMethodGetPaths.invoke(mStorageManager);
            } catch (IllegalArgumentException e) {
     
            } catch (IllegalAccessException e) {
     
            } catch (InvocationTargetException e) {
     
            } catch (Exception e) {
     
            }
    	}
        
        if(mGetVolumeState != null) {
            try {
            	for(int i = 0; i < ret.length; ++i) {
            		String status = (String)mGetVolumeState.invoke(mStorageManager, ret[i]);
            		if(Environment.MEDIA_MOUNTED.equals(status) || Environment.MEDIA_MOUNTED_READ_ONLY.equals(status)) {
            			;
            		} else {
            			ret[i] = null;
            		}
            	}
            } catch (IllegalArgumentException e) {
     
            } catch (IllegalAccessException e) {
     
            } catch (InvocationTargetException e) {
     
            } catch (Exception e) {
     
            }
        }
        
		return ret;
    }
    
    private static native void nativeTouchesBegin(final int id, final float x, final float y);
    private static native void nativeTouchesEnd(final int id, final float x, final float y);
    private static native void nativeTouchesMove(final int[] ids, final float[] xs, final float[] ys);
    private static native void nativeTouchesCancel(final int[] ids, final float[] xs, final float[] ys);
    public static native boolean nativeKeyAction(final int keyCode, final boolean isPress);
    public static native void nativeCharInput(final int keyCode);
    public static native void nativeCommitText(String text, int newCursorPosition);
    
    private static native void nativeInsertText(final String text);
    public static native void nativeDeleteBackward();
    private static native String nativeGetContentText();
    private static native void nativeHoverMoved(final float x, final float y);
    private static native void nativeMouseScrolled(final float scroll);
    
    class KR2GLSurfaceView extends Cocos2dxGLSurfaceView {

        public KR2GLSurfaceView(final Context context) {
            super(context);
        }

        public KR2GLSurfaceView(final Context context, final AttributeSet attrs) {
            super(context, attrs);
        }
        
        @Override
        public void insertText(final String pText) {
        	nativeInsertText(pText);
        }

        @Override
        public void deleteBackward() {
        	nativeDeleteBackward();
        }

        @Override
        public boolean onKeyDown(final int pKeyCode, final KeyEvent pKeyEvent) {
            switch (pKeyCode) {
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_MENU:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                	nativeKeyAction(pKeyCode, true);
                    return true;
                default:
                    return super.onKeyDown(pKeyCode, pKeyEvent);
            }
        }

        @Override
        public boolean onKeyUp(final int pKeyCode, final KeyEvent pKeyEvent) {
            switch (pKeyCode) {
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_MENU:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                	nativeKeyAction(pKeyCode, false);
                    return true;
                default:
                    return super.onKeyUp(pKeyCode, pKeyEvent);
            }
        }
        
        @Override
        public boolean onHoverEvent(final MotionEvent pMotionEvent) {
            final int pointerNumber = pMotionEvent.getPointerCount();
            final float[] xs = new float[pointerNumber];
            final float[] ys = new float[pointerNumber];
            for (int i = 0; i < pointerNumber; i++) {
                xs[i] = pMotionEvent.getX(i);
                ys[i] = pMotionEvent.getY(i);
            }
            
        	switch(pMotionEvent.getActionMasked()) {
        	case MotionEvent.ACTION_HOVER_MOVE:
        		nativeHoverMoved(xs[0], ys[0]);
        		break;
        	}
        	return true;
        }
        
        @Override
        public boolean onTouchEvent(final MotionEvent pMotionEvent) {
        	
            // these data are used in ACTION_MOVE and ACTION_CANCEL
            final int pointerNumber = pMotionEvent.getPointerCount();
            final int[] ids = new int[pointerNumber];
            final float[] xs = new float[pointerNumber];
            final float[] ys = new float[pointerNumber];

            for (int i = 0; i < pointerNumber; i++) {
                ids[i] = pMotionEvent.getPointerId(i);
                xs[i] = pMotionEvent.getX(i);
                ys[i] = pMotionEvent.getY(i);
            }

            switch (pMotionEvent.getAction() & MotionEvent.ACTION_MASK) {
                case MotionEvent.ACTION_POINTER_DOWN:
                    final int indexPointerDown = pMotionEvent.getAction() >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                    final int idPointerDown = pMotionEvent.getPointerId(indexPointerDown);
                    final float xPointerDown = pMotionEvent.getX(indexPointerDown);
                    final float yPointerDown = pMotionEvent.getY(indexPointerDown);
                    nativeTouchesBegin(idPointerDown, xPointerDown, yPointerDown);
                    break;

                case MotionEvent.ACTION_DOWN:
                    // there are only one finger on the screen
                    final int idDown = pMotionEvent.getPointerId(0);
                    final float xDown = xs[0];
                    final float yDown = ys[0];
                    nativeTouchesBegin(idDown, xDown, yDown);
                    break;

                case MotionEvent.ACTION_MOVE:
                	nativeTouchesMove(ids, xs, ys);
                    break;

                case MotionEvent.ACTION_POINTER_UP:
                    final int indexPointUp = pMotionEvent.getAction() >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                    final int idPointerUp = pMotionEvent.getPointerId(indexPointUp);
                    final float xPointerUp = pMotionEvent.getX(indexPointUp);
                    final float yPointerUp = pMotionEvent.getY(indexPointUp);
                    nativeTouchesEnd(idPointerUp, xPointerUp, yPointerUp);
                    break;

                case MotionEvent.ACTION_UP:
                    // there are only one finger on the screen
                    final int idUp = pMotionEvent.getPointerId(0);
                    final float xUp = xs[0];
                    final float yUp = ys[0];
                    nativeTouchesEnd(idUp, xUp, yUp);
                    break;

                case MotionEvent.ACTION_CANCEL:
                	nativeTouchesCancel(ids, xs, ys);
                    break;
            }

            /*
            if (BuildConfig.DEBUG) {
                Cocos2dxGLSurfaceView.dumpMotionEvent(pMotionEvent);
            }
            */
            return true;
        }
        
		@TargetApi(Build.VERSION_CODES.HONEYCOMB_MR1) @Override  
        public boolean onGenericMotionEvent(MotionEvent event) {
        	switch (event.getActionMasked()) {
	        case MotionEvent.ACTION_SCROLL:
	        	float v = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
	        	nativeMouseScrolled(-v);
                return true;
            default:
            	break;
        	}
        	return super.onGenericMotionEvent(event);
        }
    }
    
    //@Override
    // ## fix private function
//    public Cocos2dxGLSurfaceView onCreateView() {
//        Cocos2dxGLSurfaceView glSurfaceView = new KR2GLSurfaceView(this);
//    	hideSystemUI();
//
//        // this line is need on some device if we specify an alpha bits
//        if(this.mGLContextAttrs[3] > 0) glSurfaceView.getHolder().setFormat(PixelFormat.TRANSLUCENT);
//
//        Cocos2dxEGLConfigChooser chooser = new Cocos2dxEGLConfigChooser(this.mGLContextAttrs);
//        glSurfaceView.setEGLConfigChooser(chooser);
//
//        return glSurfaceView;
//    }
    
    public int get_res_sd_operate_step() { return -1; }

    static void requireLEXA(final String path) {
		msgHandler.post(new Runnable() {
			@Override
			public void run() {
				guideDialogForLEXA(path);
			}
		});
    }
    static void guideDialogForLEXA(final String path) {
    	AlertDialog.Builder builder = new AlertDialog.Builder(sInstance);
    	ImageView image = new ImageView(sInstance);
    	image.setImageResource(sInstance.get_res_sd_operate_step());
    	builder
    		.setView(image)
    		.setTitle(path)
    		.setPositiveButton("OK", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    triggerStorageAccessFramework();
                }
            })
            .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                	// nothing to do
                }
            })
            .show();
    }
    
    static final boolean isWritable(final File file) {
        if(file==null)
            return false;
        boolean isExisting = file.exists();

        try {
            FileOutputStream output = new FileOutputStream(file, true);
            try {
                output.close();
            }
            catch (IOException e) {
                // do nothing.
            }
        }
        catch (FileNotFoundException e) {
            return false;
        }
        boolean result = file.canWrite();

        // Ensure that file is not created during this process.
        if (!isExisting) {
            file.delete();
        }

        return result;
    }

    static final boolean isWritableNormal(final String path) {
        boolean ret = isWritableNormalOrSaf(path);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestExternalWrite();
            return isWritableNormalOrSaf(path);
        }
        return ret;
    }


    static final boolean isWritableNormalOrSaf(final String path) {

        Log.i("kr2activaty","check path " + path + "permision");

    	Context c = sInstance;
    	File folder = new File(path);
    	folder.mkdir();
    	// Log.d("ke2activate", String.format("%b  and  %b", folder.exists(), folder.isDirectory()));
        if (!folder.exists() || !folder.isDirectory()) {
           return false;
        }

        // Find a non-existing file in this directory.
        int i = 0;
        File file;
        do {
            String fileName = "AugendiagnoseDummyFile" + (++i);
            file = new File(folder, fileName);
        }
        while (file.exists());

        // First check regular writability
        Log.d("ke2activate", String.format("%b  ", isWritable(file)));
        if (isWritable(file)) {
            return true;
        }

        // Next check SAF writability.
        DocumentFile document = getDocumentFile(file, false,c);
        if (document == null) return false;

        if (document == null) {
            return false;
        }

        // This should have created the file - otherwise something is wrong with access URL.
        boolean result = document.canWrite() && file.exists();

        // Ensure that the dummy file is not remaining.
        document.delete();
        DocumentFile.fromFile(folder).delete();

        return result;
    }
    
    @TargetApi(Build.VERSION_CODES.KITKAT)
    private static String[] getExtSdCardPaths(Context context) {
        List<String> paths = new ArrayList<String>();
        for (File file : context.getExternalFilesDirs("external")) {
            if (file != null && !file.equals(context.getExternalFilesDir("external"))) {
                int index = file.getAbsolutePath().lastIndexOf("/Android/data");
                if (index < 0) {
                    Log.w("FileUtils", "Unexpected external file dir: " + file.getAbsolutePath());
                } else {
                    String path = file.getAbsolutePath().substring(0, index);
                    try {
                        path = new File(path).getCanonicalPath();
                    }
                    catch (IOException e) {
                        // Keep non-canonical path.
                    }
                    paths.add(path);
                }
            }
        }
        //if(paths.isEmpty())paths.add("/storage/sdcard1");
        return paths.toArray(new String[0]);
    }
    static String[] _extSdPaths;

    public static String getExtSdCardFolder(final File file,Context context) {
    	if(_extSdPaths == null)
    		_extSdPaths = getExtSdCardPaths(context);
        try {
            for (int i = 0; i < _extSdPaths.length; i++) {
                if (file.getCanonicalPath().startsWith(_extSdPaths[i])) {
                    return _extSdPaths[i];
                }
            }
        }
        catch (IOException e) {
            return null;
        }
        return null;
    }
    
    public static boolean isOnExtSdCard(final File file,Context c) {
        return getExtSdCardFolder(file,c) != null;
    }
    
    public static DocumentFile getDocumentFile(final File file, final boolean isDirectory,Context context) {
        try { return StorageAccess.resolve(context, file.getPath(), true, isDirectory); }
        catch (Exception e) { Log.w("StorageAccess", "Cannot resolve document", e); return null; }
    }
    
    static public boolean RenameFile(String from, String to) {
        return StorageAccess.rename(sInstance, from, to);
    }
    
    public static final boolean deleteFilesInFolder(final File folder,Context context) {
        boolean totalSuccess = true;
        if(folder==null)
            return false;
        if (folder.isDirectory()) {
            for (File child : folder.listFiles()) {
                deleteFilesInFolder(child, context);
            }

            if (!folder.delete())
                totalSuccess = false;
        } else {

            if (!folder.delete())
                totalSuccess = false;
        }
        return totalSuccess;
    }

    static public boolean DeleteFile(String path) {
        return StorageAccess.delete(sInstance, path);
    }

    static public boolean RemoveDocument(String path, boolean directory) {
        return StorageAccess.removeDocument(sInstance, path, directory);
    }
    
	public static OutputStream getOutputStream(@NonNull final File target,Context context,long s)throws Exception {
	    OutputStream outStream = null;
	    try {
	        // First try the normal way
			if (isWritable(target)) {
			    // standard way
			    outStream = new FileOutputStream(target);
			} else {
			    if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.LOLLIPOP) {
			        // Storage Access Framework
			    DocumentFile targetDocument = getDocumentFile(target, false,context);
			    outStream = context.getContentResolver().openOutputStream(targetDocument.getUri());
			} else if (Build.VERSION.SDK_INT==Build.VERSION_CODES.KITKAT) {
			    // Workaround for Kitkat ext SD card
		        return MediaStoreHack.getOutputStream(context,target.getPath());
		        }
		    }
		} catch (Exception e) {
		    Log.e("FileUtils",
    			"Error when copying file from " +  target.getAbsolutePath(), e);
	    }
	  return outStream;
    }

    
    static public boolean WriteFile(String path, byte data[]) {
        return StorageAccess.write(sInstance, path, data);
    }
    
    public static int OpenDocument(String path, int access) {
        return StorageAccess.open(sInstance, path, access);
    }
    public static long[] StatDocument(String path) {
        return StorageAccess.stat(sInstance, path);
    }
    public static String[] ListDocuments(String path) {
        return StorageAccess.list(sInstance, path);
    }
    public static String[] DocumentRoots() {
        return StorageAccess.roots(sInstance);
    }

    static public boolean CreateFolders(String path) {
        return StorageAccess.mkdirs(sInstance, path);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
		if (gameControls != null) gameControls.onWindowFocusChanged(hasFocus);

        //SDLActivity.mHasFocus = hasFocus;
        if (hasFocus) {
        	hideSystemUI();
        }
    }
    
    @TargetApi(Build.VERSION_CODES.HONEYCOMB)
    void doSetSystemUiVisibility() {
		int uiOpts = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
		        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
		        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
		        | View.SYSTEM_UI_FLAG_FULLSCREEN
		        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
		        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
		getWindow().getDecorView().setSystemUiVisibility(uiOpts);
    }

    private static native void nativeRequestSystemUiVisibility();
    private static native void nativeSetSafTreeUri(String uri);
    private static native String nativeGetSafTreeUri();
    private static native void nativeSetStartupArgs(String startupPath, String[] args);
    void hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) nativeRequestSystemUiVisibility();
    }

    public static void applyHideSystemUi() {
        KR2Activity activity = sInstance;
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed() && activity.hasWindowFocus()) {
                activity.doSetSystemUiVisibility();
            }
        });
    }
    
    static public String getLocaleName() {
    	Locale defloc = Locale.getDefault();
    	String lang = defloc.getLanguage();
    	String country = defloc.getCountry();
    	if(!country.isEmpty()) {
    		lang += "_";
    		lang += country.toLowerCase();
    	}
    	return lang;
    }
    
    static public void exit() {
    	System.exit(0);
    }
    
    static final int ORIENT_VERTICAL = 1;
    static final int ORIENT_HORIZONTAL = 2;
    
    static public void setOrientation(int orient) {
    	if(orient == ORIENT_VERTICAL) {
    		sInstance.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    	} else if(orient == ORIENT_HORIZONTAL) {
    		sInstance.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    	}
    }
    
    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
	static public void triggerStorageAccessFramework() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        sInstance.startActivityForResult(intent, 3);
    }

    @SuppressLint("WrongConstant")
    @TargetApi(Build.VERSION_CODES.KITKAT)
    protected void onActivityResult(int requestCode, int responseCode, Intent intent) {
        if (requestCode == 3) {
            Uri treeUri = null;
            if (responseCode == Activity.RESULT_OK) {
                // Get Uri from Storage Access Framework.
                treeUri = intent.getData();
                // Persist URI - this is required for verification of writability.
                if (treeUri != null) {
                    String uriStr = treeUri.toString();
                    Sp.edit().putString("URI", uriStr).commit();
                    // Mirror the URI into the engine's GlobalPreference.xml so the
                    // cross-platform config layer is aware of the granted tree.
                    nativeSetSafTreeUri(uriStr);
                }
            }

            // If not confirmed SAF, or if still not writable, then revert settings.
            if (responseCode != Activity.RESULT_OK) {
                return;
            }

            // After confirmation, update stored value of folder.
            // Persist access permissions.
            final int takeFlags = intent.getFlags()
                    & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getContentResolver().takePersistableUriPermission(treeUri, takeFlags);
        }
    }

}
