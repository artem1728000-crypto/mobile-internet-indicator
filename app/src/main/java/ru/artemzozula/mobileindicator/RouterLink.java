package ru.artemzozula.mobileindicator;

import android.content.Intent;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.RouteInfo;
import android.net.Network;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.net.Inet4Address;
import java.net.InetAddress;

record RouterLink(String address, String gateway) {
    static boolean isWifi(NetworkCapabilities caps) {
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    static Network activeWifi(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        Network active = manager.getActiveNetwork();
        if (active != null && isWifi(manager.getNetworkCapabilities(active))) return active;
        Network candidate = null;
        for (Network network : manager.getAllNetworks()) {
            if (!isWifi(manager.getNetworkCapabilities(network))) continue;
            if (candidate != null) return null;
            candidate = network;
        }
        return candidate;
    }

    @SuppressWarnings("deprecation")
    static String ssid(Context context, Network network) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = manager.getNetworkCapabilities(network);
        if (!isWifi(caps)) return "";
        try {
            String name = android.os.Build.VERSION.SDK_INT >= 29 && caps.getTransportInfo() instanceof WifiInfo info
                    ? info.getSSID() : "";
            if (name == null || name.isEmpty() || WifiManager.UNKNOWN_SSID.equals(name)) {
                if (!network.equals(activeWifi(context))) return "";
                WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
                WifiInfo info = wifi == null ? null : wifi.getConnectionInfo();
                name = info == null ? "" : info.getSSID();
            }
            if (name == null || WifiManager.UNKNOWN_SSID.equals(name)) return "";
            if (name.length() > 1 && name.startsWith("\"") && name.endsWith("\""))
                return name.substring(1, name.length() - 1);
            return name;
        } catch (SecurityException ignored) {
            return "";
        }
    }

    static RouterLink from(LinkProperties properties) {
        if (properties == null) return new RouterLink("", "");
        String address = "";
        for (LinkAddress link : properties.getLinkAddresses()) {
            InetAddress ip = link.getAddress();
            if (ip instanceof Inet4Address && !ip.isLinkLocalAddress() && !ip.isLoopbackAddress()
                    && !ip.isAnyLocalAddress()) {
                address = ip.getHostAddress();
                break;
            }
        }
        for (RouteInfo route : properties.getRoutes()) {
            InetAddress ip = route.getGateway();
            if (route.isDefaultRoute() && ip instanceof Inet4Address && !ip.isAnyLocalAddress()
                    && !ip.isLoopbackAddress() && !ip.isMulticastAddress()
                    && !address.isEmpty() && !address.equals(ip.getHostAddress())) {
                return new RouterLink(address, ip.getHostAddress());
            }
        }
        return new RouterLink(address, "");
    }

    Intent browserIntent(Context context, Network network) {
        return new Intent(context, RouterActivity.class)
                .putExtra("gateway", gateway)
                .putExtra("network", network.getNetworkHandle());
    }
}
