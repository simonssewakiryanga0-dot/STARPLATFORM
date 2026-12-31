import React, { useEffect, useState } from "react";
import { StyleSheet, Text, View } from "react-native";
import NetInfo from "@react-native-community/netinfo";
import {
  flushMobileOfflineQueue,
  listQueuedMobileMutations,
} from "../offline/offlineQueue";

interface Props {
  onConnectivityChange?: (isOffline: boolean) => void;
}

/**
 * Monitors connectivity via @react-native-community/netinfo, displays a subtle
 * offline/sync banner, and automatically flushes the AsyncStorage FIFO mutation
 * queue when the device reconnects.
 */
export function OfflineSyncBanner({ onConnectivityChange }: Props) {
  const [isOffline, setIsOffline] = useState(false);
  const [bannerText, setBannerText] = useState<string | null>(null);
  const [bannerTone, setBannerTone] = useState<"offline" | "syncing" | "synced">("offline");

  useEffect(() => {
    let active = true;
    const unsubscribe = NetInfo.addEventListener(async (state) => {
      const offline = state.isConnected === false || state.isInternetReachable === false;
      if (!active) return;
      setIsOffline(offline);
      onConnectivityChange?.(offline);

      if (offline) {
        const pending = await listQueuedMobileMutations();
        setBannerTone("offline");
        setBannerText(
          pending.length > 0
            ? `You are offline — ${pending.length} change(s) saved locally for sync.`
            : "You are offline — changes will sync automatically when online."
        );
      } else {
        const pending = await listQueuedMobileMutations();
        if (pending.length > 0) {
          setBannerTone("syncing");
          setBannerText(`Back online — syncing ${pending.length} item(s)...`);
          const res = await flushMobileOfflineQueue();
          if (!active) return;
          if (res.synced > 0) {
            setBannerTone("synced");
            setBannerText(`All changes synced (${res.synced} item(s)).`);
            setTimeout(() => {
              if (active) setBannerText(null);
            }, 3500);
          } else {
            setBannerText(null);
          }
        } else {
          setBannerText(null);
        }
      }
    });

    return () => {
      active = false;
      unsubscribe();
    };
  }, [onConnectivityChange]);

  if (!bannerText && !isOffline) {
    return null;
  }

  return (
    <View
      style={[
        styles.banner,
        bannerTone === "offline"
          ? styles.offlineBg
          : bannerTone === "syncing"
            ? styles.syncingBg
            : styles.syncedBg,
      ]}
    >
      <Text style={styles.text}>
        {bannerText || "You are offline — changes saved locally."}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  banner: {
    paddingHorizontal: 14,
    paddingVertical: 7,
    alignItems: "center",
    justifyContent: "center",
  },
  offlineBg: { backgroundColor: "#92400e" },
  syncingBg: { backgroundColor: "#0d47a1" },
  syncedBg: { backgroundColor: "#166534" },
  text: {
    color: "#ffffff",
    fontSize: 12,
    fontWeight: "700",
    textAlign: "center",
  },
});
