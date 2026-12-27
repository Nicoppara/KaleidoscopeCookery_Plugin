package com.dirges.kaleidoscope.tavern.signage;

import java.util.ArrayList;
import java.util.List;

/** Wrap before positioning so the scale and anchor use the visible line count. */
public record BoardTextLayout(int width,int maximumLines,int lineHeight,float pixel,double baseline,String text,int lines) {
    public static BoardTextLayout of(String text,boolean sandwich,boolean large){
        int width=sandwich?55:large?232:63,maximum=sandwich?8:11,height=sandwich?10:12;
        float pixel=sandwich?.01f:.012f;
        var rows=wrap(text,width,maximum,sandwich);
        return new BoardTextLayout(width,maximum,height,pixel,sandwich?1.06:1.535,String.join("\n",rows),rows.size());
    }

    private static List<String> wrap(String text,int width,int maximum,boolean bold) {
        var rows=new ArrayList<String>(maximum);
        int start=0;
        while (rows.size()<maximum) {
            int end=start,space=-1,used=0;
            while (end<text.length()) {
                int cp=text.codePointAt(end);
                if (cp=='\n' || cp=='\r') break;
                if (cp==' ') space=end;
                int advance=advance(cp,bold);
                if (used+advance>width) break;
                used+=advance;
                end+=Character.charCount(cp);
            }
            if (end==text.length()) {
                rows.add(text.substring(start));
                break;
            }
            char stop=text.charAt(end);
            if (stop=='\n' || stop=='\r') {
                rows.add(text.substring(start,end));
                start=end+1;
                if (stop=='\r' && start<text.length() && text.charAt(start)=='\n') start++;
            } else if (space>start) {
                rows.add(text.substring(start,space));
                start=space+1;
            } else {
                rows.add(text.substring(start,end));
                start=end;
            }
        }
        return rows;
    }

    // Vanilla default font advances, including the inter-glyph gap. Estimate
    // unifont characters with a full-width cell. Sandwich boards use bold.
    static int advance(int cp,boolean bold) {
        if (cp==0x200c) return 0;
        int width=switch (cp) {
            case '!', '\'', ',', '.', ':', ';', 'i', '|' -> 2;
            case '`', 'l' -> 3;
            case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 4;
            case '<', '>', 'f', 'k' -> 5;
            case '@', '~' -> 7;
            default -> cp>=33 && cp<=126 ? 6 : 9;
        };
        return width+(bold?1:0);
    }

    // ItemDisplay reverses model Z. Project the text baseline onto the front
    // of base_sandwich_board and deco_sandwich_board, with a small depth bias.
    public static final double SLOPE = Math.toRadians(-22.5);
    public double boardDepth(){
        double centerY=13.7724/16, centerZ=(8-6.71986)/16;
        return centerZ+(0.875/16+.003)/Math.cos(SLOPE)+(bottom()-centerY)*Math.tan(SLOPE);
    }
    public double top(){return baseline+19*pixel;}
    // TextDisplay uses ten pixels per row; keep the top fixed while the source chalkboard's twelve-pixel spacing remains pending.
    public double bottom(){return top()-((lines-1)*10+9)*pixel;}
}
