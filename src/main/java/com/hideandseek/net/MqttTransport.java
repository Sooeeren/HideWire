package com.hideandseek.net;

import com.hideandseek.HideAndSeekClient;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Relay transport. Every client (host included) connects OUTWARD to an MQTT broker,
 * so nobody has to open a port on their router.
 */
public final class MqttTransport {
    public interface StatusListener { void onStatus(boolean connected, String text); }

    private final String brokerUri;
    private final String topic;
    private final Consumer<byte[]> onMessage;
    private final StatusListener onStatus;
    private MqttAsyncClient client;

    public MqttTransport(String brokerUri, String topic, Consumer<byte[]> onMessage, StatusListener onStatus) {
        this.brokerUri = brokerUri;
        this.topic = topic;
        this.onMessage = onMessage;
        this.onStatus = onStatus;
    }

    public void connect() {
        Thread t = new Thread(() -> {
            try {
                client = new MqttAsyncClient(brokerUri, "hns-" + UUID.randomUUID().toString().substring(0, 12), new MemoryPersistence());
                client.setCallback(new MqttCallbackExtended() {
                    @Override public void connectComplete(boolean reconnect, String serverURI) {
                        try {
                            client.subscribe(topic, 1);
                            onStatus.onStatus(true, reconnect ? "Reconnected" : "Connected");
                        } catch (MqttException e) {
                            onStatus.onStatus(false, "Subscribe failed: " + e.getMessage());
                        }
                    }
                    @Override public void connectionLost(Throwable cause) {
                        onStatus.onStatus(false, "Connection lost, reconnecting...");
                    }
                    @Override public void messageArrived(String t, MqttMessage message) {
                        onMessage.accept(message.getPayload());
                    }
                    @Override public void deliveryComplete(IMqttDeliveryToken token) { }
                });
                MqttConnectOptions o = new MqttConnectOptions();
                o.setAutomaticReconnect(true);
                o.setCleanSession(true);
                o.setKeepAliveInterval(20);
                o.setConnectionTimeout(15);
                o.setMaxInflight(500);
                onStatus.onStatus(false, "Connecting to relay...");
                client.connect(o).waitForCompletion(20000);
            } catch (Exception e) {
                HideAndSeekClient.LOG.warn("Relay connect failed", e);
                onStatus.onStatus(false, "Relay connect failed: " + e.getMessage());
            }
        }, "HideAndSeek-MQTT-connect");
        t.setDaemon(true);
        t.start();
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    public void publish(byte[] payload) {
        if (!isConnected()) return;
        try {
            client.publish(topic, payload, 1, false);
        } catch (MqttException e) {
            HideAndSeekClient.LOG.debug("Publish failed: {}", e.getMessage());
        }
    }

    public void close() {
        MqttAsyncClient c = client;
        client = null;
        if (c == null) return;
        Thread t = new Thread(() -> {
            try {
                if (c.isConnected()) c.disconnect(1000).waitForCompletion(2000);
            } catch (Exception ignored) {
            }
            try {
                c.close(true);
            } catch (Exception ignored) {
            }
        }, "HideAndSeek-MQTT-close");
        t.setDaemon(true);
        t.start();
    }
}
