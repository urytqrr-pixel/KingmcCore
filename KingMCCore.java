package net.kingmc.core;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.IOException;
import java.util.*;

public final class KingMCCore extends JavaPlugin implements Listener, CommandExecutor {
    private final Map<UUID, Double> money = new HashMap<>();
    private final Map<UUID, Long> shards = new HashMap<>();
    private final Map<Integer, Auction> auctions = new LinkedHashMap<>();
    private YamlConfiguration data;
    private File dataFile;
    private NamespacedKey pickKey;
    private int nextAuction = 1;

    @Override public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        data = YamlConfiguration.loadConfiguration(dataFile);
        loadBalances();
        pickKey = new NamespacedKey(this, "king_pickaxe_uses");
        for (String cmd : List.of("shop","bal","pay","shards","shard","ah","sell","kingpickaxe"))
            Objects.requireNonNull(getCommand(cmd)).setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("KingMCCore enabled. Initial core build.");
    }
    @Override public void onDisable() { saveData(); }
    private void loadBalances() {
        for (String k : data.getConfigurationSection("money") == null ? Set.<String>of() : data.getConfigurationSection("money").getKeys(false))
            try { money.put(UUID.fromString(k), data.getDouble("money."+k)); } catch (Exception ignored) {}
        for (String k : data.getConfigurationSection("shards") == null ? Set.<String>of() : data.getConfigurationSection("shards").getKeys(false))
            try { shards.put(UUID.fromString(k), data.getLong("shards."+k)); } catch (Exception ignored) {}
    }
    private void saveData() {
        data.set("money", null); data.set("shards", null);
        money.forEach((id,v)->data.set("money."+id, v));
        shards.forEach((id,v)->data.set("shards."+id, v));
        try { data.save(dataFile); } catch (IOException e) { getLogger().severe("Could not save data.yml: "+e.getMessage()); }
    }
    private double bal(UUID id) { return money.getOrDefault(id, (double)getConfig().getInt("starting-balance",1000)); }
    private long shard(UUID id) { return shards.getOrDefault(id,0L); }
    private void msg(CommandSender s,String m) { s.sendMessage("§8[§5KINGMC§8] §f"+m); }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        money.putIfAbsent(e.getPlayer().getUniqueId(), (double)getConfig().getInt("starting-balance",1000));
        saveData();
    }
    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String n=c.getName().toLowerCase(Locale.ROOT);
        if (n.equals("shop")) { if(s instanceof Player p) openShop(p); else msg(s,"Players only."); return true; }
        if (n.equals("bal")) { if(s instanceof Player p) msg(s,"Balance: §a$"+String.format(Locale.US,"%,.0f",bal(p.getUniqueId()))); else msg(s,"Players only."); return true; }
        if (n.equals("shards")) { if(s instanceof Player p) msg(s,"Shards: §d"+shard(p.getUniqueId())); else msg(s,"Players only."); return true; }
        if (n.equals("pay")) {
            if (!(s instanceof Player p) || a.length!=2) { msg(s,"Usage: /pay <player> <amount>"); return true; }
            Player target=Bukkit.getPlayerExact(a[0]); double amount=parseDouble(a[1]);
            if(target==null||amount<=0||bal(p.getUniqueId())<amount){msg(s,"Player/amount invalid or insufficient funds.");return true;}
            money.put(p.getUniqueId(),bal(p.getUniqueId())-amount); money.put(target.getUniqueId(),bal(target.getUniqueId())+amount);
            saveData(); msg(p,"Sent $"+amount+" to "+target.getName()); msg(target,"Received $"+amount+" from "+p.getName()); return true;
        }
        if (n.equals("shard")) {
            if(!s.hasPermission("kingmc.admin")||a.length!=3){msg(s,"Usage: /shard <give|take|set> <player> <amount>");return true;}
            OfflinePlayer t=Bukkit.getOfflinePlayer(a[1]); long amount=parseLong(a[2]); if(amount<0){msg(s,"Invalid amount.");return true;}
            long old=shard(t.getUniqueId());
            switch(a[0].toLowerCase(Locale.ROOT)){case "give"->shards.put(t.getUniqueId(),old+amount);case "take"->shards.put(t.getUniqueId(),Math.max(0,old-amount));case "set"->shards.put(t.getUniqueId(),amount);default->{msg(s,"Use give, take or set.");return true;}}
            saveData(); msg(s,"Updated shards for "+t.getName()); return true;
        }
        if (n.equals("kingpickaxe")) {
            if(!(s instanceof Player p)){msg(s,"Players only.");return true;}
            if(a.length==1&&a[0].equalsIgnoreCase("buy")){
                int price=getConfig().getInt("pickaxe.price",250);
                if(shard(p.getUniqueId())<price){msg(p,"Not enough shards.");return true;}
                shards.put(p.getUniqueId(),shard(p.getUniqueId())-price);
                ItemStack item=new ItemStack(Material.DIAMOND_PICKAXE); ItemMeta meta=item.getItemMeta();
                meta.setDisplayName("§d§lKING 3x3 PICKAXE"); meta.setLore(List.of("§7Mines a 3x3 area","§eUses: "+getConfig().getInt("pickaxe.uses",5000)));
                meta.getPersistentDataContainer().set(pickKey,PersistentDataType.INTEGER,getConfig().getInt("pickaxe.uses",5000)); item.setItemMeta(meta);
                p.getInventory().addItem(item); saveData(); msg(p,"Purchased your 3x3 pickaxe."); return true;
            }
            msg(p,"Usage: /kingpickaxe buy"); return true;
        }
        if (n.equals("sell")) {
            if(!(s instanceof Player p)){msg(s,"Players only.");return true;}
            ItemStack hand=p.getInventory().getItemInMainHand(); if(hand.getType().isAir()){msg(p,"Hold an item first.");return true;}
            double price=getConfig().getDouble("shop."+hand.getType().name().toLowerCase(Locale.ROOT),0);
            if(price<=0){msg(p,"This item has no configured sell price.");return true;}
            double total=price*hand.getAmount(); p.getInventory().setItemInMainHand(null);
            money.put(p.getUniqueId(),bal(p.getUniqueId())+total); saveData(); msg(p,"Sold items for $"+String.format(Locale.US,"%,.0f",total)); return true;
        }
        if (n.equals("ah")) {
            if(!(s instanceof Player p)){msg(s,"Players only.");return true;}
            if(a.length==1&&a[0].equalsIgnoreCase("sell")){
                ItemStack hand=p.getInventory().getItemInMainHand(); if(hand.getType().isAir()){msg(p,"Hold an item first.");return true;}
                auctions.put(nextAuction,new Auction(p.getUniqueId(),p.getName(),hand.clone(),1000)); p.getInventory().setItemInMainHand(null);
                msg(p,"Listed as #"+nextAuction+" for $1000. (Prototype fixed price)"); nextAuction++; return true;
            }
            msg(p,"Auction listings: "+auctions.size()+" | Use /ah sell while holding an item."); return true;
        }
        return false;
    }
    private void openShop(Player p) {
        Inventory inv=Bukkit.createInventory(null,27,"§5§lKINGMC SHOP");
        Material[] mats={Material.DIAMOND,Material.IRON_INGOT,Material.GOLDEN_APPLE,Material.OBSIDIAN,Material.END_CRYSTAL,Material.ELYTRA};
        int[] slots={10,11,12,13,14,15};
        for(int i=0;i<mats.length;i++){ItemStack it=new ItemStack(mats[i]);ItemMeta m=it.getItemMeta();double price=getConfig().getDouble("shop."+mats[i].name().toLowerCase(Locale.ROOT),0);m.setDisplayName("§d"+pretty(mats[i])+" §8- §a$"+String.format(Locale.US,"%,.0f",price));m.setLore(List.of("§7Click to buy 1"));it.setItemMeta(m);inv.setItem(slots[i],it);}
        p.openInventory(inv);
    }
    @EventHandler public void onClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p)||!e.getView().getTitle().equals("§5§lKINGMC SHOP"))return;
        e.setCancelled(true); ItemStack clicked=e.getCurrentItem(); if(clicked==null||clicked.getType().isAir())return;
        double price=getConfig().getDouble("shop."+clicked.getType().name().toLowerCase(Locale.ROOT),0);
        if(price<=0||bal(p.getUniqueId())<price){msg(p,"Invalid item or not enough money.");return;}
        if(!p.getInventory().addItem(new ItemStack(clicked.getType())).isEmpty()){msg(p,"Inventory full.");return;}
        money.put(p.getUniqueId(),bal(p.getUniqueId())-price);saveData();msg(p,"Purchased "+pretty(clicked.getType())+".");
    }
    private String pretty(Material m){String x=m.name().toLowerCase(Locale.ROOT).replace('_',' ');return Character.toUpperCase(x.charAt(0))+x.substring(1);}
    private double parseDouble(String s){try{return Double.parseDouble(s);}catch(Exception e){return -1;}}
    private long parseLong(String s){try{return Long.parseLong(s);}catch(Exception e){return -1;}}
    private record Auction(UUID seller,String sellerName,ItemStack item,double price){}
}
