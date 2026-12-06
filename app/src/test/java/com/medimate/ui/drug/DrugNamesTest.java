package com.medimate.ui.drug;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DrugNamesTest {

    @Test
    public void unifiesUnitsSpacingAndDropsParentheses() {
        assertEquals("삼성로수바스타틴정 5mg", DrugNames.display("삼성로수바스타틴정5밀리그램(로수바스타틴칼슘)"));
        assertEquals("케이로틴정 5mg", DrugNames.display("케이로틴정5mg(로수바스타틴칼슘)"));
        assertEquals("로수젯정 10/5mg", DrugNames.display("로수젯정10/5밀리그램"));
        assertEquals("슈다펜정 100mg", DrugNames.display("슈다펜정 100 밀리그람"));
        assertEquals("한림브렌딜정", DrugNames.display("한림브렌딜정(말레인산시네파짓)(수출명:바소디스탈정)"));
        assertEquals("아세클낙정", DrugNames.display("아세클낙정(아세클로페낙)"));
        assertEquals("칸단테플러스정 16/12.5mg", DrugNames.display("칸단테플러스정16/12.5mg"));
        assertEquals("시럽 2mL", DrugNames.display("시럽 2 밀리리터"));
    }

    @Test
    public void keepsNamesWithoutDoseAsIs() {
        assertEquals("타이레놀8시간이알서방정", DrugNames.display("타이레놀8시간이알서방정"));
        assertEquals("", DrugNames.display(null));
        assertEquals("(성분)", DrugNames.display("(성분)"));
    }
}
