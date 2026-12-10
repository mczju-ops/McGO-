package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 生化抽僵尸人数：20%、至少 1、永远留 1 名人类。 */
class ZombiePickerTest {

    @Test
    void 二十人房四只僵尸() {
        assertEquals(4, ZombiePicker.count(20, 20, 1));
    }

    @Test
    void 十人房两只四人房一只() {
        assertEquals(2, ZombiePicker.count(10, 20, 1));
        assertEquals(1, ZombiePicker.count(4, 20, 1));
        assertEquals(1, ZombiePicker.count(3, 20, 1));
    }

    @Test
    void 两人房最多一只且留一个人类() {
        assertEquals(1, ZombiePicker.count(2, 20, 1));
    }

    @Test
    void 一人房不开局() {
        assertEquals(0, ZombiePicker.count(1, 20, 1));
        assertEquals(0, ZombiePicker.count(0, 20, 1));
    }
}
