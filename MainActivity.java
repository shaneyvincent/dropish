package studio.shy.dropish;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final String DIR = Environment.DIRECTORY_DOWNLOADS + "/Drop!sh/";
    private static final int navy=0xff091729, tile=0xff162b43, sky=0xff69caff, dim=0xffb1c8de, white=Color.WHITE;
    private static final int PICK=119;
    private TextView status, detail, retry;
    private ProgressBar progress;
    private volatile boolean busy;
    private boolean visible, checking;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int version;
    private DragAndDropPermissions dragGrant;
    private final Runnable check = this::refresh;

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private <T extends View> T add(LinearLayout parent,T child,int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(top); parent.addView(child,p); return child;
    }
    private LinearLayout line(LinearLayout parent,int top) {
        LinearLayout row=add(parent,new LinearLayout(this),top);
        row.setGravity(Gravity.CENTER_VERTICAL); return row;
    }
    private TextView text(LinearLayout parent,String label,int sp,int color,boolean bold,int top) {
        TextView v=add(parent,new TextView(this),top);
        v.setText(label); v.setTextSize(sp); v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        v.setLineSpacing(dp(2),1f); return v;
    }
    private ImageView icon(LinearLayout parent,String name,int w,int h,String alt) {
        ImageView v=new ImageView(this);
        v.setImageResource(getResources().getIdentifier(name,"drawable",getPackageName()));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        parent.addView(v,new LinearLayout.LayoutParams(dp(w),dp(h))); v.setContentDescription(alt); return v;
    }
    private void expand(TextView label) {
        label.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
    }
    private void tappable(View view,View.OnClickListener action){
        view.setForeground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x4469caff),null,shape(white,16)));
        view.setFocusable(true); view.setOnClickListener(action);
    }
    private void tile(LinearLayout row,String title,String glyph,String path,String type){
        LinearLayout button=new LinearLayout(this);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1f);
        if(row.getChildCount()!=0) p.leftMargin=dp(10);
        row.addView(button,p);
        button.setMinimumHeight(dp(56)); button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(dp(12),dp(9),dp(8),dp(9)); button.setBackground(shape(tile,16));
        icon(button,glyph,23,23,null);
        TextView caption=text(button,title,15,white,true,0); expand(caption);
        caption.setPadding(dp(8),0,0,0);
        if(row.getChildCount()==2){
            row.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                int min=(int)Math.ceil(caption.getPaint().measureText("Screenshots"))+dp(60);
                boolean stack=r-l<2*min+dp(10);
                int orientation=stack?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL;
                if(row.getOrientation()!=orientation){
                    row.setOrientation(orientation);
                    for(int j=0;j<2;j++){
                        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(stack?-1:0,-2,stack?0:1);
                        if(j>0){if(stack)lp.topMargin=dp(9);else lp.leftMargin=dp(10);}
                        row.getChildAt(j).setLayoutParams(lp);
                    }
                }
            });
        }
        button.setContentDescription(title); tappable(button,v->pick(path,type));
    }
    private void pick(String path,String type){
        if(busy) return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        if(path!=null) i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents","primary:"+path));
        try { startActivityForResult(i,PICK); }
        catch(ActivityNotFoundException e){ Toast.makeText(this,"Use Share → Drop!sh in your files app.",Toast.LENGTH_LONG).show(); }
    }
    private static final String SHY_SITE="https://s-h-y.com/";
    private static final String SOUND_PREF="phoneSounds";
    private TextView soundText;
    private LinearLayout soundButton;
    private FrameLayout soundTrack;
    private ImageView soundThumb;
    private android.media.SoundPool pool;
    private int preparedClip, savedClip, pendingClip;
    private final Set<Integer> loaded=new HashSet<>();
    private final Runnable clearPending=()->pendingClip=0;

    private void loadSounds(){
        try{
            android.media.AudioAttributes usage=new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            pool=new android.media.SoundPool.Builder().setMaxStreams(1).setAudioAttributes(usage).build();
            pool.setOnLoadCompleteListener((source,id,result)->{
                if(source!=pool || result!=0)return;
                loaded.add(id);
                if(id==pendingClip){pendingClip=0; play(id);}
            });
            preparedClip=pool.load(this,getResources().getIdentifier("prepared","raw",getPackageName()),1);
            savedClip=pool.load(this,getResources().getIdentifier("saved","raw",getPackageName()),1);
        }catch(RuntimeException unavailable){releaseSounds();}
    }
    private void releaseSounds(){
        pendingClip=0;
        handler.removeCallbacks(clearPending);
        if(pool!=null){pool.release();pool=null;}
        loaded.clear();
    }
    private boolean soundOn(){return prefs.getBoolean(SOUND_PREF,true);}
    private void play(int clip){
        if(!visible || !soundOn() || pool==null || clip==0)return;
        try {
            android.media.AudioManager audio=getSystemService(android.media.AudioManager.class);
            if(audio==null || audio.getRingerMode()!=android.media.AudioManager.RINGER_MODE_NORMAL)return;
            if(!loaded.contains(clip)){
                pendingClip=clip; handler.removeCallbacks(clearPending);
                handler.postDelayed(clearPending,1200); return;
            }
            pool.play(clip,1,1,1,0,1);
        }catch(RuntimeException ignored){} // Sound is optional even if the audio device changes.
    }
    private void addSoundSwitch(LinearLayout parent){
        soundButton=add(parent,new LinearLayout(this),12);
        soundButton.setGravity(Gravity.CENTER_VERTICAL);
        soundButton.setMinimumHeight(dp(56));
        soundButton.setPadding(dp(16),dp(9),dp(12),dp(9));
        soundButton.setBackground(shape(0xff10243a,16));
        soundText=text(soundButton,"Sound on",15,white,true,0);
        expand(soundText);
        soundText.setPadding(0,0,dp(12),0);
        soundTrack=new FrameLayout(this);
        soundTrack.setPadding(dp(4),dp(3),dp(4),dp(3));
        soundButton.addView(soundTrack,new LinearLayout.LayoutParams(dp(56),dp(31)));
        soundThumb=new ImageView(this);
        soundThumb.setImageResource(getResources().getIdentifier("drop","drawable",getPackageName()));
        soundThumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        soundTrack.addView(soundThumb,new FrameLayout.LayoutParams(dp(25),dp(25)));
        soundButton.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.setClassName("android.widget.Switch"); info.setCheckable(true);info.setChecked(soundOn());
            }
        });
        soundButton.setContentDescription("Phone sounds");
        soundText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        soundButton.setSoundEffectsEnabled(false);
        tappable(soundButton,v->{
            prefs.edit().putBoolean(SOUND_PREF,!soundOn()).apply();
            drawSwitch();
            if(soundOn())play(preparedClip);
            else {pendingClip=0;if(pool!=null)pool.autoPause();}
        });
        drawSwitch();
    }
    private void drawSwitch(){
        boolean on=soundOn();
        soundText.setText(on?"Sound on":"Sound off");
        soundTrack.setBackground(shape(on?sky:0xff39506a,16));
        soundThumb.setColorFilter(on?0xff6a321b:white);
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)soundThumb.getLayoutParams();
        p.gravity=Gravity.CENTER_VERTICAL|(on?Gravity.END:Gravity.START);
        soundThumb.setLayoutParams(p);
    }
    private void addSiteButton(LinearLayout footer){
        LinearLayout link=new LinearLayout(this);
        link.setGravity(Gravity.CENTER); link.setContentDescription("Open SHY website");
        footer.addView(link,new LinearLayout.LayoutParams(dp(78),dp(48)));
        LinearLayout badge=new LinearLayout(this);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(shape(tile,15));
        link.addView(badge,new LinearLayout.LayoutParams(dp(74),dp(34)));
        icon(badge,"shy",39,21,null);
        icon(badge,"outbound",16,16,null);
        tappable(link,v->{
            try{ startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(SHY_SITE)).addCategory(Intent.CATEGORY_BROWSABLE)); }
            catch(ActivityNotFoundException e){ Toast.makeText(this,"Open "+SHY_SITE+" in a browser.",Toast.LENGTH_LONG).show(); }
        });
    }
    private void header(LinearLayout main){
        LinearLayout header=line(main,0);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        icon(header,"bird",52,52,null);
        FrameLayout slot=new FrameLayout(this);
        LinearLayout.LayoutParams remaining=new LinearLayout.LayoutParams(0,dp(52),1f);
        remaining.leftMargin=dp(12);
        header.addView(slot,remaining);
        ImageView title=new ImageView(this);
        title.setImageResource(getResources().getIdentifier("wordmark","drawable",getPackageName()));
        title.setContentDescription("Drop!sh");
        title.setAccessibilityHeading(true);
        title.setAdjustViewBounds(true);
        title.setScaleType(ImageView.ScaleType.FIT_CENTER);
        title.setMaxWidth(dp(168));
        title.setMaxHeight(dp(48));
        slot.addView(title,new FrameLayout.LayoutParams(-2,-2,Gravity.RIGHT|Gravity.CENTER_VERTICAL));
    }
    @Override protected void onDestroy(){releaseSounds();super.onDestroy();}
    private void help(){
        new android.app.AlertDialog.Builder(this).setTitle("Transfer over USB")
            .setMessage("1   Open Drop!sh on the Mac. Plug in your unlocked phone and choose File transfer in the USB notification.\n\n2   Tap a folder here or use Share → Drop!sh in another app. In split screen, drag files from a compatible app onto Send to Mac.\n\n3   Check Receive on the Mac before unplugging. Change the destination there. Extra copies stay in "+DIR+" until you remove them.\n\nBelow Audio and All files, the brown switch turns on phone sounds for prepared files and confirmed transfers. White mutes them. Mac sounds are separate.\n\nIf available, set Default USB configuration to File transfer in Developer options. This applies to all USB hosts. Use trusted ports and leave debugging off.")
            .setPositiveButton("Done",null).setNeutralButton("USB setup",(d,n)->{
                try {startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));}
                catch(Exception e) {startActivity(new Intent(Settings.ACTION_SETTINGS));}
            }).show();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences("receipts",MODE_PRIVATE);
        try {version=(int)getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode();}
        catch(Exception e){ version=8; }
        ScrollView sc=new ScrollView(this); sc.setBackgroundColor(navy);
        sc.setFillViewport(true);
        sc.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets safe=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            }else{
                v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            }
            return i;
        });
        getWindow().setStatusBarColor(navy); getWindow().setNavigationBarColor(navy);
        LinearLayout main=new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(17),dp(12),dp(17),dp(10));
        sc.addView(main,new ScrollView.LayoutParams(-1,-2)); setContentView(sc);
        loadSounds();
        header(main);
        LinearLayout box=add(main,new LinearLayout(this),13); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18),dp(17),dp(18),dp(17));
        GradientDrawable border=shape(0xff103455,21); border.setStroke(dp(1),0xff387fa8); box.setBackground(border);
        LinearLayout action=line(box,0);
        icon(action,"mac",30,30,null);
        TextView route=text(action,"Send to Mac",23,white,true,0); expand(route);
        route.setPadding(dp(10),0,0,0);
        icon(action,"choose",25,25,null);
        text(box,"Select files or drop them here",16,sky,true,12);
        text(box,"Saves to Downloads unless you change it on your Mac.",14,dim,false,4);
        tappable(box,v->pick(null,"*/*"));
        box.setOnDragListener((v,event)->{
            switch(event.getAction()){
                case DragEvent.ACTION_DRAG_STARTED: return !busy;
                case DragEvent.ACTION_DRAG_ENTERED: v.setBackground(shape(0xff185680,21)); return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED: v.setBackground(border); return true;
                case DragEvent.ACTION_DROP:
                    if(busy) return false;
                    LinkedHashSet<Uri> list=new LinkedHashSet<>();
                    addClip(list,event.getClipData());
                    if(list.isEmpty()) return false;
                    dragGrant=requestDragAndDropPermissions(event); receive(list,null); return true;
                default: return true;
            }
        });
        LinearLayout feedback=add(main,new LinearLayout(this),13);
        feedback.setOrientation(LinearLayout.VERTICAL);
        feedback.setPadding(dp(5),dp(5),dp(5),dp(4));
        status=text(feedback,"Ready to send",18,white,true,0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail=text(feedback,"Open Drop!sh on your Mac and connect by USB. You can also use Share → Drop!sh.",14,dim,false,4);
        progress=add(feedback,new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal),9);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(sky)); progress.setVisibility(View.GONE);
        retry=text(feedback,"Check again",14,sky,true,2); retry.setMinHeight(dp(44)); retry.setGravity(Gravity.CENTER_VERTICAL);
        retry.setVisibility(View.GONE); tappable(retry,v->{refresh(); Toast.makeText(this,"Checking for a Mac receipt…",Toast.LENGTH_SHORT).show();});
        text(main,"ON THIS PHONE",12,sky,true,14).setLetterSpacing(.13f);
        LinearLayout r=line(main,11);
        tile(r,"Recents","clock",null,"*/*"); tile(r,"Downloads","down","Download","*/*");
        r=line(main,10); tile(r,"Screenshots","screen","Pictures/Screenshots","image/*"); tile(r,"Camera","camera","DCIM/Camera","*/*");
        r=line(main,10); tile(r,"Videos","video",null,"video/*"); tile(r,"Pictures","photo","Pictures","image/*");
        r=line(main,10); tile(r,"Audio","audio",null,"audio/*"); tile(r,"All files","folder","","*/*");
        addSoundSwitch(main);
        main.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1f));
        View rule=new View(this); rule.setBackgroundColor(0xff233a51);
        LinearLayout.LayoutParams ruleSize=new LinearLayout.LayoutParams(-1,dp(1)); ruleSize.topMargin=dp(17);
        main.addView(rule,ruleSize);
        LinearLayout footer=line(main,6);
        TextView help=text(footer,"USB setup",14,sky,true,0); expand(help);
        help.setMinHeight(dp(48)); help.setGravity(Gravity.CENTER_VERTICAL);
        tappable(help,v->help());
        addSiteButton(footer);
        LinearLayout credit=new LinearLayout(this); credit.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        footer.addView(credit,new LinearLayout.LayoutParams(0,-2,1f));
        TextView ver=text(credit,"v1.8",12,dim,false,0); expand(ver);
        ver.setGravity(Gravity.END|Gravity.CENTER_VERTICAL); ver.setPadding(0,0,dp(5),0);
        ver.setSingleLine(true);
        ver.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
        ImageView sign=icon(credit,"shaney",39,34,"Shaney"); sign.setColorFilter(white); sign.setAlpha(.56f);
        credit.addOnLayoutChangeListener((v,l,t,right,b,ol,ot,or,ob)->ver.setVisibility(right-l<dp(72)?View.GONE:View.VISIBLE));
        new Thread(this::announce,"Drop!sh version").start();
        if(state==null) {
            Intent intent=getIntent(); String actionName=intent.getAction();
            if(Intent.ACTION_SEND.equals(actionName)||Intent.ACTION_SEND_MULTIPLE.equals(actionName)) {
                LinkedHashSet<Uri> list=new LinkedHashSet<>();
                try {
                    if (Intent.ACTION_SEND.equals(actionName)) { Uri u=intent.getParcelableExtra(Intent.EXTRA_STREAM); if(u!=null) list.add(u); }
                    else {ArrayList<Uri> uris=intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if(uris!=null) list.addAll(uris);}
                    addClip(list,intent.getClipData()); receive(list,intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
                } catch(RuntimeException e){ detail.setText("Select the files here to try again."); }
            }
        }
    }
    private void addClip(Set<Uri> list,ClipData clip) {
        if(clip!=null) for(int i=0;i<clip.getItemCount();i++){
            Uri u=clip.getItemAt(i).getUri(); if(u!=null) list.add(u);
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK||result!=RESULT_OK||data==null)return;
        LinkedHashSet<Uri> list=new LinkedHashSet<>();
        if(data.getData()!=null) list.add(data.getData());
        addClip(list,data.getClipData()); receive(list,null);
    }
    private Uri publish(String name,byte[] bytes) throws Exception {
        ContentResolver r=getContentResolver();
        ContentValues row=new ContentValues();
        row.put(MediaStore.MediaColumns.RELATIVE_PATH,DIR);
        row.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        row.put(MediaStore.MediaColumns.MIME_TYPE,"text/plain");
        row.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri u=r.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),row);
        if(u==null)throw new IOException();
        try {
            try(OutputStream out=r.openOutputStream(u,"w")){out.write(bytes);}
            row.clear(); row.put(MediaStore.MediaColumns.IS_PENDING,0);
            if(r.update(u,row,null,null)==0) throw new IOException();
            return u;
        } catch(Exception bad){r.delete(u,null,null);throw bad;}
    }
    private boolean matches(Uri u,String expected){
        try(InputStream in=getContentResolver().openInputStream(u)){
            byte[] bytes=new byte[expected.length()];
            new DataInputStream(in).readFully(bytes);
            return in.read()==-1 && expected.equals(new String(bytes,"UTF-8"));
        } catch(Exception e){return false;}
    }
    private synchronized void announce(){
        String content="Drop!sh"+version;
        String saved=prefs.getString("report","");
        if(!saved.isEmpty() && matches(Uri.parse(saved),content))return;
        try {
            Uri marker=publish("DSV_"+version+"_"+System.currentTimeMillis()+".txt",content.getBytes("UTF-8"));
            prefs.edit().putString("report",marker.toString()).apply();
        } catch(Exception ignored){} // Unavailable storage must never block a transfer.
    }
    @Override protected void onResume(){super.onResume();visible=true;drawSwitch();refresh();}
    @Override protected void onPause(){visible=false;pendingClip=0;handler.removeCallbacks(check);super.onPause();}
    private void refresh(){
        handler.removeCallbacks(check);
        if(!visible || busy || checking)return;
        String token=prefs.getString("last","");
        if(token.isEmpty()) return;
        checking=true;
        new Thread(()->{
            Set<String> ids=new LinkedHashSet<>(prefs.getStringSet("batch",Collections.emptySet()));
            int confirmed=0;
            for(String id:ids){
                String marker=prefs.getString("id."+id,"");
                if("ok".equals(marker)) {confirmed++; continue;}
                if(!marker.isEmpty() && matches(Uri.parse(marker),"DONE "+id)) {
                    confirmed++;
                    prefs.edit().putString("id."+id,"ok").apply();
                }
            }
            final int saved=confirmed;
            runOnUiThread(()->{
                checking=false;
                if(!visible || busy || isDestroyed())return;
                if(!token.equals(prefs.getString("last",""))){refresh();return;}
                int n=ids.size(), failed=prefs.getInt("failed",0);
                String problem=failed==0?"":"  "+failed+" couldn’t be prepared. Check access and phone storage.";
                if(n==0) {
                    status.setText("Couldn’t send"); detail.setText("Select local files and check phone storage.");return;
                }
                boolean done=saved==n;
                if(done && token.equals(prefs.getString("pendingSound",""))){
                    prefs.edit().remove("pendingSound").apply();
                    long elapsed=System.currentTimeMillis()-prefs.getLong("time",0);
                    if(elapsed>=0 && elapsed<600000)play(savedClip);
                }
                long age=System.currentTimeMillis()-prefs.getLong("time",0);
                status.setText(done?(n==1?"1 file saved on Mac":n+" files saved on Mac"):
                    (saved>0?saved+" of "+n+" saved on Mac":(age<15000?"Waiting for Mac":"Check your Mac")));
                status.setTextColor(done?sky:white);
                detail.setText((done?"Last transfer confirmed. Open the receiving folder on your Mac.":
                    (age<15000?"Keep your phone unlocked. Open Drop!sh on your Mac to receive.":
                    "No receipt yet. Check Receive on the Mac before sending again. Some phones only confirm on the Mac."))+problem);
                retry.setVisibility(done?View.GONE:View.VISIBLE);
                if(!done)handler.postDelayed(check,age<60000?1100:5000);
            });
        },"Drop!sh receipts").start();
    }
    private void releaseDrag(){
        if(dragGrant!=null){dragGrant.release();dragGrant=null;}
    }
    private void receive(Set<Uri> list,CharSequence text){
        if(busy)return;
        list.removeIf(u->u==null||!"content".equals(u.getScheme()));
        if(list.isEmpty() && (text==null||text.length()==0)) {
            releaseDrag(); Toast.makeText(this,"Select local files to share.",Toast.LENGTH_LONG).show(); return;
        }
        busy=true; retry.setVisibility(View.GONE);
        status.setTextColor(white); status.setText("Preparing files…"); detail.setText("Keep the phone unlocked.");
        progress.setVisibility(View.VISIBLE); progress.setIndeterminate(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(()->{
            Set<String> ids=new LinkedHashSet<>();
            int total=Math.max(1,list.size());
            if(list.isEmpty())list.add(null);
            int index=0;
            for(Uri src:list) {
                if(isDestroyed()||isFinishing())break;
                String key=UUID.randomUUID().toString().replace("-","");
                try {
                    index++;
                    if(src==null){
                        byte[] bytes=text.toString().getBytes("UTF-8");
                        byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
                        StringBuilder stamp=new StringBuilder();
                        for(int j=0;j<12;j++)stamp.append(String.format(Locale.ROOT,"%02x",hash[j]&255));
                        publish("DS1_"+key+"_"+stamp+"_Shared text.txt",bytes);
                    } else stage(src,index,total,key);
                    ids.add(key);
                    Uri marker=publish("DR4_"+key+".txt",("WAIT "+key).getBytes("UTF-8"));
                    prefs.edit().putString("id."+key,marker.toString()).apply();
                } catch(Exception ignored){} // A missing receipt does not invalidate a published file.
            }
            String batch=UUID.randomUUID().toString();
            prefs.edit().putString("last",batch).putStringSet("batch",ids)
                .putString("pendingSound",ids.isEmpty()||!soundOn()?"":batch)
                .putLong("time",System.currentTimeMillis()).putInt("failed",total-ids.size()).apply();
            runOnUiThread(()->{
                busy=false; releaseDrag();
                if(isDestroyed())return;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                progress.setVisibility(View.GONE);
                if(!ids.isEmpty())play(preparedClip);
                refresh();
            });
        },"Drop!sh file copy").start();
    }
    private void stage(Uri src,int index,int count,String nonce) throws Exception {
        ContentResolver resolver = getContentResolver();
        String name = "File-" + System.currentTimeMillis();
        long size = -1;
        try (Cursor cur = resolver.query(src,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)) {
            if (cur!=null && cur.moveToFirst()) {
                if (!cur.isNull(0)) name = cur.getString(0);
                if (!cur.isNull(1)) size = cur.getLong(1);
            }
        }
        name = name.replace('/','_').replace('\\','_');
        if (name.isEmpty() || name.startsWith(".")) name = "File-" + name;
        name = name.replaceAll("[\\p{Cntrl}]", "_");
        int dot = name.lastIndexOf('.');
        String suffix = dot > 0 && name.length()-dot < 18 ? name.substring(dot) : "";
        String stem = name.substring(0,name.length()-suffix.length());
        while ((stem+suffix).getBytes("UTF-8").length>172 && !stem.isEmpty())
            stem=stem.substring(0,stem.offsetByCodePoints(stem.length(),-1));
        name = stem + suffix;

        java.security.MessageDigest hash = java.security.MessageDigest.getInstance("SHA-256");
        final String shown = name;
        final long length = size;
        runOnUiThread(()->{
            status.setText("Preparing " + index + " of " + count);
            detail.setText(shown); progress.setIndeterminate(length<=0); progress.setProgress(0);
        });
        ContentValues data = new ContentValues();
        data.put(MediaStore.MediaColumns.DISPLAY_NAME,"staging_"+nonce+"_"+name);
        String type = resolver.getType(src);
        data.put(MediaStore.MediaColumns.MIME_TYPE,type!=null?type:"application/octet-stream");
        data.put(MediaStore.MediaColumns.RELATIVE_PATH,DIR);
        data.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri dest = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),data);
        if (dest==null) throw new IOException();
        boolean complete = false;
        try {
            long total=0, last=0;
            try (InputStream in = resolver.openInputStream(src); OutputStream out = resolver.openOutputStream(dest,"w")) {
                if (in==null || out==null) throw new IOException();
                byte[] bytes = new byte[256*1024]; int read;
                while ((read=in.read(bytes))!=-1) {
                    if (isFinishing() || isDestroyed()) throw new IOException();
                    out.write(bytes,0,read); hash.update(bytes,0,read); total+=read;
                    if (length>0 && SystemClock.elapsedRealtime()-last>100) {
                        final int pct=(int)(100.0*total/length); last=SystemClock.elapsedRealtime();
                        runOnUiThread(()->progress.setProgress(pct));
                    }
                }
            }
            if (size>=0 && size!=total) throw new IOException();
            // Publish the final name only after the stream closes and the size is checked.
            StringBuilder stamp = new StringBuilder();
            byte[] digest = hash.digest();
            for(int i=0;i<12;i++) stamp.append(String.format(Locale.ROOT,"%02x",digest[i]&255));
            data.clear();
            data.put(MediaStore.MediaColumns.DISPLAY_NAME,"DS1_"+nonce+"_"+stamp+"_"+name);
            data.put(MediaStore.MediaColumns.IS_PENDING,0);
            complete = resolver.update(dest,data,null,null)>0;
            if (!complete) throw new IOException();
        } finally {
            if (!complete) resolver.delete(dest,null,null);
        }
    }
}
