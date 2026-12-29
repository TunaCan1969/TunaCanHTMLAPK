package com.tunacan.htmlapk;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.security.SecureRandom;
import android.text.Editable;
import android.text.TextWatcher;

public class MainActivity extends Activity {
  EditText token, appName;
  TextView status;
  Uri selected;
  static final int PICK=41;
  final String owner="TunaCan1969", repo="TunaCanHTMLAPK", workflow="build-apk.yml";
  public void onCreate(Bundle b){ super.onCreate(b);
    LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(32,36,32,24);
    TextView title=new TextView(this); title.setText("TunaCan HTML APK Üretici"); title.setTextSize(24); title.setGravity(17); root.addView(title);
    TextView info=new TextView(this); info.setText("HTML/CSS/JS projenizi ZIP olarak seçin. GitHub erişim anahtarınızla gerçek APK derleyin."); info.setTextSize(15); root.addView(info);
    appName=new EditText(this); appName.setHint("Üretilecek uygulamanın adı"); appName.setText("TunaCan Uygulamam"); root.addView(appName);
    token=new EditText(this); token.setHint("GitHub token (repo + actions izinleri)"); token.setInputType(129); root.addView(token);
    loadSavedToken();
    token.addTextChangedListener(new TextWatcher(){ public void beforeTextChanged(CharSequence s,int st,int count,int after){} public void onTextChanged(CharSequence s,int st,int before,int count){} public void afterTextChanged(Editable e){ saveToken(e.toString()); }});
    Button pick=new Button(this); pick.setText("HTML PROJESİ ZIP SEÇ"); root.addView(pick); pick.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("application/zip");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK);});
    Button go=new Button(this); go.setText("APK OLUŞTUR"); root.addView(go); go.setOnClickListener(v->{if(selected==null){say("Önce ZIP dosyası seçin.");return;} if(token.getText().toString().trim().isEmpty()){say("GitHub token gerekli.");return;} new Thread(()->build()).start();});
    status=new TextView(this); status.setText("Hazır."); status.setTextSize(14); root.addView(status); setContentView(root);
  }
  // Token is encrypted with an Android Keystore AES-GCM key and stored only on this device.
  static final String KEY_ALIAS="TunaCanHtmlApkTokenKey";
  void loadSavedToken(){
    try{
      android.content.SharedPreferences p=getSharedPreferences("secure_settings",MODE_PRIVATE);
      String encoded=p.getString("github_token","");
      if(encoded.isEmpty()) return;
      byte[] all=android.util.Base64.decode(encoded,android.util.Base64.NO_WRAP);
      byte[] iv=Arrays.copyOfRange(all,0,12);
      byte[] data=Arrays.copyOfRange(all,12,all.length);
      KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
      SecretKey key=(SecretKey)ks.getKey(KEY_ALIAS,null);
      Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
      String plain=new String(cipher.doFinal(data),"UTF-8");
      token.setText(plain);
    }catch(Exception ex){
      getSharedPreferences("secure_settings",MODE_PRIVATE).edit().remove("github_token").apply();
    }
  }
  void saveToken(String value){
    try{
      android.content.SharedPreferences p=getSharedPreferences("secure_settings",MODE_PRIVATE);
      if(value==null || value.trim().isEmpty()){p.edit().remove("github_token").apply();return;}
      KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
      SecretKey key=(SecretKey)ks.getKey(KEY_ALIAS,null);
      if(key==null){
        KeyGenerator kg=KeyGenerator.getInstance("AES","AndroidKeyStore");
        android.security.keystore.KeyGenParameterSpec spec=new android.security.keystore.KeyGenParameterSpec.Builder(KEY_ALIAS,android.security.keystore.KeyProperties.PURPOSE_ENCRYPT|android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
          .setRandomizedEncryptionRequired(true).build();
        kg.init(spec); key=kg.generateKey();
      }
      Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE,key);
      byte[] encrypted=cipher.doFinal(value.trim().getBytes("UTF-8"));
      byte[] iv=cipher.getIV(), all=new byte[iv.length+encrypted.length];
      System.arraycopy(iv,0,all,0,iv.length); System.arraycopy(encrypted,0,all,iv.length,encrypted.length);
      p.edit().putString("github_token",android.util.Base64.encodeToString(all,android.util.Base64.NO_WRAP)).apply();
    }catch(Exception ex){runOnUiThread(()->status.setText("Token güvenli kaydedilemedi: "+ex.getMessage()));}
  }
  void say(String s){runOnUiThread(()->status.setText(s));}
  String detectProjectName(Uri uri){
    String zipName="";
    try(android.database.Cursor cur=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
      if(cur!=null && cur.moveToFirst()) zipName=cur.getString(0);
    }catch(Exception ignored){}
    if(zipName.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) zipName=zipName.substring(0,zipName.length()-4);
    try(InputStream raw=getContentResolver().openInputStream(uri); java.util.zip.ZipInputStream zis=new java.util.zip.ZipInputStream(raw)){
      java.util.zip.ZipEntry entry;
      while((entry=zis.getNextEntry())!=null){
        if(!entry.isDirectory() && entry.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".html")){
          String file=entry.getName().substring(entry.getName().lastIndexOf('/')+1);
          String name=file.replaceFirst("(?i)\\.html$","");
          name=name.replaceFirst("(?i)[ _-]+v?\\\\d+(?:\\\\.\\\\d+){1,3}$","").trim();
          if(!name.isEmpty() && !name.equalsIgnoreCase("index")) return name.replace('_',' ').replace('-',' ').trim();
        }
      }
    }catch(Exception ignored){}
    return zipName.replace('_',' ').replace('-',' ').trim();
  }
  public void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==PICK&&c==RESULT_OK&&d!=null){selected=d.getData();String detected=detectProjectName(selected);if(!detected.isEmpty()){appName.setText(detected);say("ZIP seçildi. Uygulama adı otomatik alındı: "+detected);}else say("ZIP seçildi: "+selected.getLastPathSegment());}}
  String api(String path,String method,JSONObject body)throws Exception{
    URL u=new URL("https://api.github.com"+path); HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setRequestMethod(method);c.setRequestProperty("Authorization","Bearer "+token.getText().toString().trim());c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
    if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes("UTF-8"));}}
    int code=c.getResponseCode();InputStream in=code<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)out.write(buf,0,n);String s=out.toString("UTF-8");if(code>=400)throw new Exception("GitHub "+code+": "+s);return s;
  }
  void build(){
    try{
      say("ZIP okunuyor…"); ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=getContentResolver().openInputStream(selected)){byte[] b=new byte[8192];int n;while((n=in.read(b))>0)bytes.write(b,0,n);}
      String b64=android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
      String zipPath="incoming/project-"+System.currentTimeMillis()+".zip";
      say("Proje GitHub'a yükleniyor…"); JSONObject upload=new JSONObject();upload.put("message","TunaCan HTML project upload");upload.put("content",b64);
      api("/repos/"+owner+"/"+repo+"/contents/"+zipPath,"PUT",upload);
      long started=System.currentTimeMillis();
      JSONObject inputs=new JSONObject();inputs.put("ref","main");JSONObject inps=new JSONObject();inps.put("project_zip",zipPath);inps.put("app_name",appName.getText().toString().trim());inputs.put("inputs",inps);
      say("Bulut derlemesi başlatılıyor…");api("/repos/"+owner+"/"+repo+"/actions/workflows/"+workflow+"/dispatches","POST",inputs);
      Thread.sleep(5000); String runJson="";
      for(int k=0;k<90;k++){
        runJson=api("/repos/"+owner+"/"+repo+"/actions/runs?branch=main&per_page=10","GET",null);
        JSONArray a=new JSONObject(runJson).getJSONArray("workflow_runs"); JSONObject run=null;
        for(int q=0;q<a.length();q++){
          JSONObject candidate=a.getJSONObject(q);
          if(!candidate.optString("event").equals("workflow_dispatch")) continue;
          String created=candidate.optString("created_at","");
          java.text.SimpleDateFormat df=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",java.util.Locale.US);
          df.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
          if(!created.isEmpty() && df.parse(created).getTime()>=started-10000){run=candidate;break;}
        }
        if(run!=null && run.getString("status").equals("completed")){
          if(!run.optString("conclusion").equals("success")) throw new Exception("Derleme başarısız. GitHub Actions günlüklerini kontrol edin.");
          long id=run.getLong("id");
          String arts=api("/repos/"+owner+"/"+repo+"/actions/runs/"+id+"/artifacts","GET",null);
          JSONArray aa=new JSONObject(arts).getJSONArray("artifacts");
          if(aa.length()==0) throw new Exception("APK çıktısı bulunamadı.");
          download(aa.getJSONObject(0).getLong("id")); return;
        }
        say("Derleniyor… ("+(k+1)+"/90)"); Thread.sleep(5000);
      }
      throw new Exception("Derleme zaman aşımına uğradı. GitHub Actions sayfasını kontrol edin.");
    }catch(Exception e){say("Hata: "+e.getMessage());}
  }
  void download(long id)throws Exception{
    say("APK indiriliyor…"); URL u=new URL("https://api.github.com/repos/"+owner+"/"+repo+"/actions/artifacts/"+id+"/zip");HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setRequestProperty("Authorization","Bearer "+token.getText().toString().trim());c.setInstanceFollowRedirects(true);InputStream in=c.getInputStream();
    File f=new File(getCacheDir(),"TunaCan-APK-artifact.zip");try(FileOutputStream o=new FileOutputStream(f)){byte[] b=new byte[8192];int n;while((n=in.read(b))>0)o.write(b,0,n);}
    String projectName=appName.getText().toString().trim().replaceAll("[\\\\/:*?\\\"<>|]", "_"); if(projectName.isEmpty()) projectName="Uygulamam"; final String apkFileName=projectName+".apk";
    java.util.zip.ZipInputStream zi=new java.util.zip.ZipInputStream(new FileInputStream(f));java.util.zip.ZipEntry e;File apk=null;while((e=zi.getNextEntry())!=null){if(e.getName().endsWith(".apk")){apk=new File(getExternalFilesDir(null),apkFileName);try(FileOutputStream o=new FileOutputStream(apk)){byte[] b=new byte[8192];int n;while((n=zi.read(b))>0)o.write(b,0,n);}break;}}zi.close();if(apk==null)throw new Exception("İndirilen pakette APK bulunamadı.");
    if(android.os.Build.VERSION.SDK_INT>=29){
      android.content.ContentValues values=new android.content.ContentValues(); values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME,apkFileName); values.put(android.provider.MediaStore.Downloads.MIME_TYPE,"application/vnd.android.package-archive");
      Uri dest=getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
      try(InputStream src=new FileInputStream(apk);OutputStream out=getContentResolver().openOutputStream(dest)){byte[] buf=new byte[8192];int n;while((n=src.read(buf))>0)out.write(buf,0,n);}
      final Uri installUri=dest;
      runOnUiThread(()->{status.setText("APK hazır. İndirilenler klasörüne kaydedildi.");Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(installUri,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(i);}catch(Exception ex){}});
    } else { final File finalApk=apk; runOnUiThread(()->status.setText("APK hazır: "+finalApk.getAbsolutePath())); }
  }
}