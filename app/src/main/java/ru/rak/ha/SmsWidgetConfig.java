package ru.rak.ha;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.widget.*;

/** Launcher configuration only. No sending, no credential access. */
public final class SmsWidgetConfig extends Activity {
 @Override public void onCreate(Bundle b){
  AppPalette p=AppPalette.read(this);setTheme(p.light?android.R.style.Theme_Material_Light_NoActionBar:android.R.style.Theme_Material_NoActionBar);super.onCreate(b);
  final int id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
  Intent result=new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);setResult(RESULT_CANCELED,result);
  if(!SmsWidget.owns(this,id)){finish();return;}
  if(!SmsWidget.configured(this)){new AlertDialog.Builder(this).setTitle("Настройте SMS в RAK HA").setMessage("Для добавления SMS-виджета нужно реальное SMS-подключение. Демо не отправляет команды.").setPositiveButton("Закрыть",(d,k)->finish()).setOnCancelListener(d->finish()).show();return;}
  final String profile=VehicleProfiles.token(this),model=SmsProfile.model(SecureStorage.prefs(this));final SmsProtocol.Command[] commands=SmsProtocol.commands(model);String[] labels=new String[commands.length];for(int i=0;i<labels.length;i++)labels[i]=commands[i].label;
  final int[] choice={SmsWidget.index(this,id)};
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Команда SMS-виджета").setSingleChoiceItems(labels,choice[0],(d,k)->{choice[0]=k;((AlertDialog)d).getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);}).setNegativeButton("Отмена",(d,k)->finish()).setPositiveButton("Добавить",(d,k)->{if(choice[0]<0||choice[0]>=commands.length||!VehicleProfiles.current(SecureStorage.prefs(this),profile)||!model.equals(SmsProfile.model(SecureStorage.prefs(this)))||!SmsWidget.owns(this,id)||!SmsWidget.configured(this)){finish();return;}if(!getSharedPreferences(SmsWidget.STORE,0).edit().putString("cmd_"+id,commands[choice[0]].code).putString("model_"+id,model).commit()){finish();return;}SmsWidget.draw(this,AppWidgetManager.getInstance(this),id);setResult(RESULT_OK,result);finish();}).setOnCancelListener(d->finish()).create();dialog.show();dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(choice[0]>=0);
 }
}
