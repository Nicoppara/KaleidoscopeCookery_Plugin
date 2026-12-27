package com.dirges.kaleidoscope.grilling.skewers;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.dirges.kaleidoscope.grilling.skewers.SkewerEatingSoundBridge.*;

class SkewerCompletionSoundTest {
    @Test void onlySilentSkewerCompletionIsRemapped() {
        Object oldEmpty=empty, oldEat=eat, oldBurp=burp;
        try {
            empty=new Object(); eat=new Object(); burp=new Object();
            assertSame(empty,completion(empty));
            consumer.set(new Object());
            assertSame(eat,completion(empty));
            assertSame(eat,completion(eat));
            assertSame(burp,completion(burp));
            Object other=new Object();
            assertSame(other,completion(other));
        } finally {
            consumer.remove();
            empty=oldEmpty; eat=oldEat; burp=oldBurp;
        }
    }
}
