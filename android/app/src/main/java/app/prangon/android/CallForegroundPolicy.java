package app.prangon.android;

/** Pure policy: ongoing service admission never grants capture and never
 * resurrects a receiver/call. Visible user action and actual media permission
 * are separate requirements; a notification must remain available for hangup. */
final class CallForegroundPolicy {
    private CallForegroundPolicy() {}
    static boolean mayArm(boolean visible,boolean userInitiated,boolean mic,boolean video,boolean camera,boolean notifications) {
        return visible && userInitiated && mic && (!video || camera) && notifications;
    }
    static boolean mayContinue(boolean serviceReady,boolean peerExists,boolean mic,boolean notifications,
                               NativeCallState.Phase phase) {
        return serviceReady && peerExists && mic && notifications
          && (phase==NativeCallState.Phase.PREPARING || phase==NativeCallState.Phase.RINGING
            || phase==NativeCallState.Phase.CONNECTING || phase==NativeCallState.Phase.CONNECTED
            || phase==NativeCallState.Phase.RECONNECTING);
    }
    static boolean cameraMayStart(boolean visible,boolean userInitiated,boolean cameraGranted) {
        return visible&&userInitiated&&cameraGranted;
    }
}
