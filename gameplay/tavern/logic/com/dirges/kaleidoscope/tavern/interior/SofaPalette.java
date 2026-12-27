package com.dirges.kaleidoscope.tavern.interior;

import java.util.Set;

/** Color belongs to the stored item, while shape/connection belongs to the shared physical block. */
public final class SofaPalette {
    private static final Set<String> COLORS=Set.of("black","blue","brown","cyan","gray","green","light_blue","light_gray","lime","magenta","orange","pink","purple","red","white","yellow");
    private SofaPalette(){ }
    public static boolean contains(String id){return id!=null&&id.startsWith("kaleidoscope_tavern:")&&id.endsWith("_sofa")&&COLORS.contains(id.substring(20,id.length()-5));}
    public static String modelPrefix(String id){if(!contains(id))throw new IllegalArgumentException("Invalid sofa item: "+id);return "show:kaleidoscope_tavern/sofa/"+id.substring(20,id.length()-5);}
    public static boolean containsStool(String id){return id!=null&&id.startsWith("kaleidoscope_tavern:")&&id.endsWith("_bar_stool")&&COLORS.contains(id.substring(20,id.length()-10));}
    public static String stoolModel(String id){if(!containsStool(id))throw new IllegalArgumentException("Invalid stool item: "+id);return "show:kaleidoscope_tavern/bar_stool/"+id.substring(20,id.length()-10)+"/body";}
}
