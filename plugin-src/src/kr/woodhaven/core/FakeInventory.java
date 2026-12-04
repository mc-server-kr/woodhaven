package kr.woodhaven.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.entity.Player;

/**
 * 이미지 메뉴 아래에 보이는 내 인벤토리 칸을 "비어 있음"으로 보이게 하는 장치.
 * 이 버전은 상자 창 아래의 인벤토리 아이템을 배경 그림 위에 그려서 그림과 겹쳐 보이기 때문이다.
 *
 * 서버의 진짜 인벤토리는 한 칸도 건드리지 않고, 클라이언트로 가는 "창 내용" 패킷만 아래 칸을 비워서 한 번 더 보낸다.
 * 그래서 어떤 일이 생겨도(서버가 꺼져도, 오류가 나도) 아이템을 잃거나 복사할 수 없다.
 * 창을 닫으면 p.updateInventory() 로 진짜 내용을 다시 보내 준다 (클라이언트 쪽 인벤토리가 잠깐 비어 보이는 것을 고친다).
 *
 * 서버 내부(NMS, 마인크래프트 원래 이름) 클래스를 리플렉션으로 부른다. 이 서버 버전(1.21.10)에 맞춘 것이고,
 * 못 찾거나 실패하면 아무 일도 하지 않는다 (그냥 아이템이 보일 뿐이다).
 */
final class FakeInventory {

    private static boolean ready;
    private static Method getHandle, getStateId, getItems, getCarried, send;
    private static Field containerMenu, containerId, connection, empty;
    private static Constructor<?> packet;
    private static String problem;

    static {
        try {
            Class<?> craftPlayer = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
            getHandle = craftPlayer.getMethod("getHandle");
            Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
            containerMenu = serverPlayer.getField("containerMenu");
            connection = serverPlayer.getField("connection");
            Class<?> menu = Class.forName("net.minecraft.world.inventory.AbstractContainerMenu");
            containerId = menu.getField("containerId");
            getStateId = menu.getMethod("getStateId");
            getItems = menu.getMethod("getItems");
            getCarried = menu.getMethod("getCarried");
            Class<?> nmsItem = Class.forName("net.minecraft.world.item.ItemStack");
            empty = nmsItem.getField("EMPTY");
            Class<?> setContent = Class.forName("net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket");
            packet = setContent.getConstructor(int.class, int.class, List.class, nmsItem); // 1.21.10: (int, int, List<ItemStack>, ItemStack)
            Class<?> listener = Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl");
            send = listener.getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
            ready = true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            problem = e.toString();
        }
    }

    private FakeInventory() {
    }

    /** 이 서버에서 쓸 수 있는가 (/wh menutest 점검용) */
    static List<String> selfTest() {
        List<String> out = new ArrayList<>();
        out.add(ready ? "§a인벤토리 숨기기 장치 사용 가능 (서버 내부 클래스를 모두 찾음)"
                : "§c인벤토리 숨기기 장치를 쓸 수 없음 (메뉴는 정상 동작, 아래 인벤토리 아이템이 보일 뿐): " + problem);
        return out;
    }

    /**
     * 지금 열려 있는 창의 아래쪽(플레이어 인벤토리) 칸을 클라이언트에서 비어 보이게 한다.
     * topSize = 위쪽(상자) 칸 수 (54). 창이 바뀌었으면 호출하는 쪽에서 확인한다
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void hidePlayerSlots(Player p, int topSize) {
        if (!ready) return;
        try {
            Object handle = getHandle.invoke(p);
            Object menu = containerMenu.get(handle);
            int id = containerId.getInt(menu);
            List items = (List) getItems.invoke(menu); // 복사본이라 진짜 인벤토리에는 영향이 없다
            Object blank = empty.get(null);
            for (int i = topSize; i < items.size(); i++) items.set(i, blank);
            Object pkt = packet.newInstance(id, (int) getStateId.invoke(menu), items, getCarried.invoke(menu));
            send.invoke(connection.get(handle), pkt);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // 실패해도 그저 아이템이 보일 뿐이다
        }
    }

    /** 창을 닫은 뒤 클라이언트 인벤토리를 진짜 내용으로 다시 맞춘다 */
    static void restore(Player p) {
        p.updateInventory();
    }
}
