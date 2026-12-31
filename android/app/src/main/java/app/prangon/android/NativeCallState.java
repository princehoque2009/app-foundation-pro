package app.prangon.android;
/** Small deterministic call state: server acceptance is not media connection. */
final class NativeCallState {
 enum Phase { IDLE, INCOMING, PREPARING, RINGING, CONNECTING, CONNECTED, RECONNECTING, FINISHED }
 private Phase phase=Phase.IDLE;private long connectedAt=-1;
 Phase phase(){return phase;}
 void begin(boolean incoming){phase=incoming?Phase.INCOMING:Phase.PREPARING;connectedAt=-1;}
 void prepare(){if(phase==Phase.INCOMING)phase=Phase.PREPARING;}
 void ringing(){if(phase==Phase.PREPARING)phase=Phase.RINGING;}
 void accepted(){if(phase==Phase.RINGING||phase==Phase.PREPARING||phase==Phase.INCOMING)phase=Phase.CONNECTING;}
 void peerConnected(long elapsed){if(phase==Phase.CONNECTING||phase==Phase.RECONNECTING||phase==Phase.CONNECTED){if(connectedAt<0)connectedAt=elapsed;phase=Phase.CONNECTED;}}
 void peerDisconnected(){if(phase==Phase.CONNECTED)phase=Phase.RECONNECTING;}
 int duration(long elapsed){return connectedAt<0?0:(int)Math.min(21600,Math.max(0,(elapsed-connectedAt)/1000));}
 void finish(){phase=Phase.FINISHED;}
 void idle(){phase=Phase.IDLE;connectedAt=-1;}
}
