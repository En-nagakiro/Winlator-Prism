package com.winlator.cmod.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class GameSaveManagerMatchingTest {

    @Rule
    public final TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void rejectsShortCjkSubstringsAndGenericCjkFolders() {
        // 2-char CJK prefix must NOT match distinct 4-5 char titles
        assertEquals(0, GameSaveManager.scoreRaw("太吾异世录", "太吾"));
        assertEquals(0, GameSaveManager.scoreRaw("太吾异世录", "太吾绘卷"));
        assertEquals(0, GameSaveManager.scoreRaw("太吾异世录", "太吾异世劫"));
        assertEquals(0, GameSaveManager.scoreRaw("三国志14", "三国"));

        // Generic CJK stopwords must score 0
        assertEquals(0, GameSaveManager.scoreRaw("太吾异世录", "游戏"));
        assertEquals(0, GameSaveManager.scoreRaw("太吾异世录", "存档"));
        assertEquals(0, GameSaveManager.scoreRaw("太吾异世录", "汉化"));

        // Exact & high-overlap CJK save folder still matches
        assertEquals(100, GameSaveManager.scoreRaw("太吾异世录", "太吾异世录"));
        assertEquals(70, GameSaveManager.scoreRaw("太吾异世录", "太吾异世录存档"));
    }

    @Test
    public void vetoesSequelAndInstallmentNumberMismatches() {
        assertEquals(0, GameSaveManager.scoreRaw("Hollow Knight", "HollowKnight2"));
        assertEquals(0, GameSaveManager.scoreRaw("Hollow Knight", "Hollow Knight 2"));
        assertEquals(0, GameSaveManager.scoreRaw("Fallout 3", "Fallout4"));
        assertEquals(0, GameSaveManager.scoreRaw("Dark Souls 2", "Dark Souls 3"));
        assertEquals(0, GameSaveManager.scoreRaw("Dark Souls II", "Dark Souls III"));
        assertEquals(0, GameSaveManager.scoreRaw("Hades", "Hades II"));
        assertEquals(0, GameSaveManager.scoreRaw("轩辕剑陆", "轩辕剑柒"));

        // Same installment number or edition suffix still matches cleanly
        assertEquals(100, GameSaveManager.scoreRaw("Cyberpunk 2077", "Cyberpunk2077"));
        assertEquals(100, GameSaveManager.scoreRaw("Dark Souls II", "DarkSoulsII"));
        assertEquals(70, GameSaveManager.scoreRaw("The Witcher 3", "Witcher 3"));
        assertEquals(70, GameSaveManager.scoreRaw("Resident Evil 4", "Resident Evil 4 Remake"));

        // Subtitled sequels extract installment from main title prefix so real save folders match
        // while cross-installment folders remain vetoed
        assertEquals("3", GameSaveManager.extractInstallmentNumber("The Witcher 3: Wild Hunt"));
        assertEquals("3", GameSaveManager.extractInstallmentNumber("巫师 3：狂猎"));
        assertEquals(70, GameSaveManager.scoreRaw("The Witcher 3: Wild Hunt", "The Witcher 3"));
        assertEquals(70, GameSaveManager.scoreRaw("巫师 3：狂猎", "巫师 3"));
        assertEquals(0, GameSaveManager.scoreRaw("The Witcher 3: Wild Hunt", "The Witcher 2"));
        assertEquals(0, GameSaveManager.scoreRaw("巫师 3：狂猎", "巫师 2"));
        assertEquals(0, GameSaveManager.scoreRaw("Dark Souls II: Scholar of the First Sin", "Dark Souls III"));
    }

    @Test
    public void discoversExactSteamAppIdBeforeFuzzyFolderNames() throws Exception {
        File profile = tempFolder.newFolder("xuser");
        File gseDir = new File(profile, "AppData/Roaming/GSE Saves/3452720");
        File decoyDir = new File(profile, "AppData/LocalLow/ConchShip/太吾绘卷");
        assertTrue(gseDir.mkdirs());
        assertTrue(decoyDir.mkdirs());

        List<String> roots = GameSaveManager.discoverInProfile(
                profile,
                Arrays.asList("太吾异世劫", "Realm of Taiwu"),
                "3452720"
        );
        assertEquals(Collections.singletonList("AppData/Roaming/GSE Saves/3452720"), roots);
    }

    @Test
    public void doesNotFalseMatchTaiwuScrollFolderForTaiwuYishilu() throws Exception {
        File profile = tempFolder.newFolder("xuser2");
        File scrollDir = new File(profile, "AppData/LocalLow/ConchShip/太吾绘卷");
        File shortDir = new File(profile, "Documents/太吾");
        assertTrue(scrollDir.mkdirs());
        assertTrue(shortDir.mkdirs());

        List<String> roots = GameSaveManager.discoverInProfile(
                profile,
                Collections.singletonList("太吾异世录"),
                ""
        );
        assertTrue("Unrelated Taiwu folders must not match 太吾异世录", roots.isEmpty());
    }
}
