package me.example.accessories;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.Locale;

public final class AccessoriesPlugin extends JavaPlugin implements Listener {

    // Index in these two arrays = index in the saved item array
    private static final int[] GUI_SLOTS = {11, 15, 13, 4, 20, 24};
    private static final AccessoryType[] TYPES = {
            AccessoryType.RING, AccessoryType.RING, AccessoryType.CAPE,
            AccessoryType.NECKLACE, AccessoryType.BRACELET, AccessoryType.BRACELET
    };

    private NamespacedKey typeKey;
    private NamespacedKey itemsKey;

    private static final class Menu implements InventoryHolder {
        private Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        typeKey = new NamespacedKey(this, "type");
        itemsKey = new NamespacedKey(this, "items");
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
    }

    // ---------- Commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) open(p);
            else sender.sendMessage("Players only.");
            return true;
        }
        if (!sender.hasPermission("accessories.admin")) {
            sender.sendMessage(Component.text("No permission.", NamedTextColor.RED));
            return true;
        }
        if (args.length < 2) return false;

        AccessoryType type;
        try {
            type = AccessoryType.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }

        if (args[0].equalsIgnoreCase("give")) {
            Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2])
                    : sender instanceof Player p ? p : null;
            if (target == null) {
                sender.sendMessage("Player not found.");
                return true;
            }
            ItemStack item = named(type.material, type.label, NamedTextColor.GOLD);
            tag(item, type);
            target.getInventory().addItem(item).values()
                    .forEach(left -> target.getWorld().dropItem(target.getLocation(), left));
            return true;
        }

        if (args[0].equalsIgnoreCase("tag") && sender instanceof Player p) {
            ItemStack held = p.getInventory().getItemInMainHand();
            if (held.isEmpty()) {
                p.sendMessage("Hold an item first.");
                return true;
            }
            tag(held, type);
            p.sendMessage("Item is now a " + type.label + ".");
            return true;
        }
        return false;
    }

    // ---------- Items and storage ----------

    private void tag(ItemStack item, AccessoryType type) {
        item.editMeta(meta -> meta.getPersistentDataContainer()
                .set(typeKey, PersistentDataType.STRING, type.name()));
    }

    private String typeOf(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
    }

    private ItemStack named(Material material, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    /** Public so your own code can read equipped accessories and apply effects. */
    public ItemStack[] load(Player p) {
        ItemStack[] items = new ItemStack[TYPES.length];
        Arrays.fill(items, ItemStack.empty());
        byte[] data = p.getPersistentDataContainer().get(itemsKey, PersistentDataType.BYTE_ARRAY);
        if (data != null) {
            ItemStack[] saved = ItemStack.deserializeItemsFromBytes(data);
            System.arraycopy(saved, 0, items, 0, Math.min(saved.length, items.length));
        }
        return items;
    }

    private void save(Player p, ItemStack[] items) {
        p.getPersistentDataContainer().set(itemsKey, PersistentDataType.BYTE_ARRAY,
                ItemStack.serializeItemsAsBytes(items));
    }

    // ---------- GUI ----------

    private void open(Player p) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, 27, Component.text("Accessories"));
        ItemStack filler = named(Material.BLACK_STAINED_GLASS_PANE, " ", NamedTextColor.BLACK);
        for (int i = 0; i < 27; i++) menu.inventory.setItem(i, filler);
        render(menu.inventory, load(p));
        p.openInventory(menu.inventory);
    }

    private void render(Inventory inv, ItemStack[] items) {
        for (int i = 0; i < TYPES.length; i++) {
            inv.setItem(GUI_SLOTS[i], items[i].isEmpty()
                    ? named(Material.LIGHT_GRAY_STAINED_GLASS_PANE, TYPES[i].label + " slot", NamedTextColor.GRAY)
                    : items[i]);
        }
    }

    // Items in the menu are never moved by vanilla logic, which prevents duplication
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu) || !(e.getWhoClicked() instanceof Player p)) return;

        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        boolean inMenu = e.getRawSlot() >= 0 && e.getRawSlot() < top.getSize();
        if (!inMenu && !e.isShiftClick()) return; // normal use of own inventory
        e.setCancelled(true);

        ItemStack[] items = load(p);
        if (!inMenu) {
            // Shift-click from inventory: equip into the first free matching slot
            ItemStack clicked = e.getCurrentItem();
            String type = typeOf(clicked);
            if (type == null) return;
            for (int i = 0; i < TYPES.length; i++) {
                if (items[i].isEmpty() && TYPES[i].name().equals(type)) {
                    items[i] = clicked.asOne();
                    clicked.setAmount(clicked.getAmount() - 1);
                    e.setCurrentItem(clicked);
                    break;
                }
            }
        } else {
            if (e.getClick() != ClickType.LEFT && e.getClick() != ClickType.RIGHT
                    && !e.isShiftClick()) return;
            int i = 0;
            while (i < GUI_SLOTS.length && GUI_SLOTS[i] != e.getRawSlot()) i++;
            if (i == GUI_SLOTS.length) return;

            ItemStack cursor = e.getView().getCursor();
            if (e.isShiftClick()) {
                // Unequip into inventory, only if there is room
                if (items[i].isEmpty() || p.getInventory().firstEmpty() == -1) return;
                p.getInventory().addItem(items[i]);
                items[i] = ItemStack.empty();
            } else if (cursor.isEmpty()) {
                if (items[i].isEmpty()) return;
                e.getView().setCursor(items[i]);
                items[i] = ItemStack.empty();
            } else {
                if (!TYPES[i].name().equals(typeOf(cursor))) return;
                if (items[i].isEmpty()) {
                    items[i] = cursor.asOne();
                    cursor.setAmount(cursor.getAmount() - 1);
                    e.getView().setCursor(cursor);
                } else if (cursor.getAmount() == 1) {
                    ItemStack old = items[i];
                    items[i] = cursor.clone();
                    e.getView().setCursor(old);
                }
            }
        }
        save(p, items);
        render(top, items);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top.getHolder() instanceof Menu
                && e.getRawSlots().stream().anyMatch(slot -> slot < top.getSize())) {
            e.setCancelled(true);
        }
    }

    // ---------- Death and crafting ----------

    @EventHandler(ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!getConfig().getBoolean("drop-on-death") || e.getKeepInventory()) return;
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        for (ItemStack item : load(p)) {
            if (!item.isEmpty() && !item.containsEnchantment(Enchantment.VANISHING_CURSE)) {
                e.getDrops().add(item);
            }
        }
        p.getPersistentDataContainer().remove(itemsKey);
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack item : e.getInventory().getMatrix()) {
            if (typeOf(item) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }
}
