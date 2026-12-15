package github.formlessdragon.appcompat.bridge.enderioae;

/**
 * Implemented by the AbstractConduit mixin so the ME conduit mixin can request EnderIO's normal
 * external-connection rescan without shadowing an inherited field directly on MEConduit.
 */
public interface EnderIOConduitDirtyAccess {

    void appcompat$markConnectionsDirty();
}
