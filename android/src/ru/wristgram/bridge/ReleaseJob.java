package ru.wristgram.bridge;
import android.app.job.JobParameters;
import android.app.job.JobService;

public final class ReleaseJob extends JobService {
 private JobParameters running;
 @Override public boolean onStartJob(JobParameters job){
  if(!Updates.prefs(this).getBoolean(Updates.AUTO,true)||Updates.checking())return false;
  running=job;
  Updates.check(this,false,()->{
   if(running==job){running=null;jobFinished(job,false);}
  });
  return true;
 }
 @Override public boolean onStopJob(JobParameters job){running=null;return false;}
}
