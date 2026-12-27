package ru.wristgram.bridge;

/** A test tap is an explicit opt-in. Returning from Settings alone never starts a recording. */
final class MicGate {
 enum Step { BLUETOOTH, MICROPHONE, MUTED, BUSY, RUN }
 static Step step(boolean bluetooth,boolean permission,boolean muted,boolean busy) {
  if(!bluetooth)return Step.BLUETOOTH;
  if(!permission)return Step.MICROPHONE;
  if(muted)return Step.MUTED;
  if(busy)return Step.BUSY;
  return Step.RUN;
 }
 static String button(boolean testing,boolean permission,boolean enabled) {
  if(testing)return "Стоп";
  if(!permission)return "Разрешить микрофон";
  return enabled?"Проверить диктовку":"Включить и проверить";
 }
 static String status(boolean permission,boolean muted,boolean enabled,boolean running,boolean serving){
  if(!permission)return "M1 · Android не разрешил запись для CmfGram";
  if(muted)return "M2 · микрофон отключён в Android. Проверь доступ к микрофону в быстрых настройках.";
  if(!enabled)return "Запись разрешена. Нажми «Включить и проверить».";
  if(running&&!serving)return "Запись разрешена. Для запуска с часов останови и снова запусти мост.";
  return "Запись разрешена · диктовка включена";
 }
}
