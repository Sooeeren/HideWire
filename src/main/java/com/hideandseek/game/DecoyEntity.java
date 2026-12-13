package com.hideandseek.game;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.world.ClientWorld;

import java.util.UUID;

/**
 * A hider's decoy: a player model that only exists on the clients (never on the server). It wears the hider's
 * skin by borrowing their tab-list entry, and stands still where it was placed.
 */
public class DecoyEntity extends OtherClientPlayerEntity {
    public final String decoyId;
    public final UUID owner;

    public DecoyEntity(ClientWorld world, String decoyId, UUID owner, String ownerName) {
        super(world, new GameProfile(UUID.nameUUIDFromBytes(("hns-decoy:" + decoyId).getBytes()), ownerName));
        this.decoyId = decoyId;
        this.owner = owner;
    }

    @Override
    protected PlayerListEntry getPlayerListEntry() {
        var nh = MinecraftClient.getInstance().getNetworkHandler();
        if (nh == null) return null;
        PlayerListEntry e = nh.getPlayerListEntry(owner);
        return e != null ? e : nh.getPlayerListEntry(getGameProfile().getName());
    }

    @Override
    public void tick() {
        // stands still: no movement interpolation from the server, it doesn't know us
        this.prevX = getX();
        this.prevY = getY();
        this.prevZ = getZ();
        this.age++;
    }
}
