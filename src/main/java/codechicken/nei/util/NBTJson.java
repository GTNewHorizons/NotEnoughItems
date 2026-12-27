package codechicken.nei.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagByte;
import net.minecraft.nbt.NBTTagByteArray;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagDouble;
import net.minecraft.nbt.NBTTagFloat;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.nbt.NBTTagShort;
import net.minecraft.nbt.NBTTagString;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

public class NBTJson {

    private static final Pattern numberPattern = Pattern
            .compile("([-+]?(?:\\d+\\.?\\d*(?:E[-+]?\\d+)?|Infinity|NaN))([bBsSlLfFdD])");

    public static String toJson(NBTTagCompound tag) {
        return toJson(toJsonObject(tag));
    }

    public static String toJson(JsonElement json) {
        return json.toString();
    }

    @SuppressWarnings("unchecked")
    public static JsonElement toJsonObject(NBTBase nbt) {
        if (nbt instanceof NBTTagCompound nbtTagCompound) {
            // NBTTagCompound
            final Map<String, NBTBase> tagMap = (Map<String, NBTBase>) nbtTagCompound.tagMap;
            final JsonObject root = new JsonObject();

            tagMap.entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .forEach(nbtEntry -> { root.add(nbtEntry.getKey(), toJsonObject(nbtEntry.getValue())); });

            return root;
        } else if (nbt instanceof NBTTagByte) {
            // Number (byte)
            return new JsonPrimitive(Byte.toString(((NBTTagByte) nbt).func_150290_f()) + 'B');
        } else if (nbt instanceof NBTTagShort) {
            // Number (short)
            return new JsonPrimitive(Short.toString(((NBTTagShort) nbt).func_150289_e()) + 'S');
        } else if (nbt instanceof NBTTagInt) {
            // Number (int)
            return new JsonPrimitive(((NBTTagInt) nbt).func_150287_d());
        } else if (nbt instanceof NBTTagLong) {
            // Number (long)
            final long value = ((NBTTagLong) nbt).func_150291_c();
            // a plain number is read back as int while it fits, so only larger values can go without the suffix
            return value == (int) value ? new JsonPrimitive(Long.toString(value) + 'L') : new JsonPrimitive(value);
        } else if (nbt instanceof NBTTagFloat) {
            // Number (float)
            return new JsonPrimitive(Float.toString(((NBTTagFloat) nbt).func_150288_h()) + 'F');
        } else if (nbt instanceof NBTTagDouble) {
            // Number (double)
            return new JsonPrimitive(Double.toString(((NBTTagDouble) nbt).func_150286_g()) + 'D');
        } else if (nbt instanceof NBTBase.NBTPrimitive) {
            // Number
            return new JsonPrimitive(((NBTBase.NBTPrimitive) nbt).func_150286_g());
        } else if (nbt instanceof NBTTagString) {
            // String
            final String string = ((NBTTagString) nbt).func_150285_a_();

            if (numberPattern.matcher(string).matches()) {
                final JsonObject custom = createCustomType(nbt);
                custom.addProperty("value", string);
                return custom;
            }

            return new JsonPrimitive(string);
        } else if (nbt instanceof NBTTagList list) {
            // Tag List
            JsonArray arr = new JsonArray();
            list.tagList.forEach(c -> arr.add(toJsonObject((NBTBase) c)));

            if (!list.tagList.isEmpty()
                    && (list.tagList.get(0) instanceof NBTTagInt || list.tagList.get(0) instanceof NBTTagByte)) {
                final JsonObject custom = createCustomType(list);
                custom.add("value", arr);
                return custom;
            }

            return arr;
        } else if (nbt instanceof NBTTagIntArray list) {
            // Int Array

            if (list.func_150302_c().length == 0) {
                return createCustomType(list);
            } else {
                JsonArray arr = new JsonArray();

                for (int i : list.func_150302_c()) {
                    arr.add(new JsonPrimitive(i));
                }

                return arr;
            }

        } else if (nbt instanceof NBTTagByteArray list) {
            // Byte Array

            if (list.func_150292_c().length == 0) {
                return createCustomType(list);
            } else {
                JsonArray arr = new JsonArray();

                for (byte i : list.func_150292_c()) {
                    arr.add(new JsonPrimitive(Byte.toString(i) + 'B'));
                }

                return arr;
            }

        } else {
            throw new IllegalArgumentException("Unsupported NBT Tag: " + NBTBase.NBTTypes[nbt.getId()] + " - " + nbt);
        }
    }

    public static NBTBase toNbt(JsonElement jsonElement) {
        if (jsonElement instanceof JsonPrimitive jsonPrimitive) {
            final String jsonString = jsonPrimitive.getAsString();

            if (jsonPrimitive.isNumber()) {
                if (!jsonString.matches("[-+]?\\d+")) return new NBTTagDouble(Double.parseDouble(jsonString));

                final long value = Long.parseLong(jsonString);
                return value == (int) value ? new NBTTagInt((int) value) : new NBTTagLong(value);
            }

            final Matcher m = numberPattern.matcher(jsonString);

            if (m.matches()) {
                final String numberString = m.group(1);

                try {
                    switch (m.group(2).charAt(0)) {
                        case 'b':
                        case 'B':
                            return new NBTTagByte(Byte.parseByte(numberString));
                        case 's':
                        case 'S':
                            return new NBTTagShort(Short.parseShort(numberString));
                        case 'l':
                        case 'L':
                            return new NBTTagLong(Long.parseLong(numberString));
                        case 'f':
                        case 'F':
                            return new NBTTagFloat(Float.parseFloat(numberString));
                        case 'd':
                        case 'D':
                            return new NBTTagDouble(Double.parseDouble(numberString));
                    }
                } catch (NumberFormatException e) {
                    // files saved before strings were marked can contain text like "300b"
                }
            }

            return new NBTTagString(jsonString);
        } else if (jsonElement instanceof JsonArray jsonArray) {
            // NBTTagIntArray or NBTTagList
            final List<NBTBase> nbtList = new ArrayList<>();

            for (JsonElement element : jsonArray) {
                nbtList.add(toNbt(element));
            }

            if (nbtList.isEmpty()) {
                return new NBTTagList();
            } else if (nbtList.stream().allMatch(n -> n instanceof NBTTagInt)) {
                return new NBTTagIntArray(nbtList.stream().mapToInt(i -> ((NBTTagInt) i).func_150287_d()).toArray());
            } else if (nbtList.stream().allMatch(n -> n instanceof NBTTagByte)) {
                final byte[] abyte = new byte[nbtList.size()];

                for (int i = 0; i < nbtList.size(); i++) {
                    abyte[i] = ((NBTTagByte) nbtList.get(i)).func_150290_f();
                }

                return new NBTTagByteArray(abyte);
            } else {
                NBTTagList nbtTagList = new NBTTagList();
                nbtList.forEach(nbtTagList::appendTag);

                return nbtTagList;
            }
        } else if (jsonElement instanceof JsonObject jsonObject) {
            // NBTTagCompound
            final NBTBase custom = restoreCustomType(jsonObject);

            if (custom == null) {
                NBTTagCompound nbtTagCompound = new NBTTagCompound();

                for (Map.Entry<String, JsonElement> jsonEntry : jsonObject.entrySet()) {
                    nbtTagCompound.setTag(jsonEntry.getKey(), toNbt(jsonEntry.getValue()));
                }

                return nbtTagCompound;
            } else {
                return custom;
            }
        }

        throw new IllegalArgumentException("Unhandled element " + jsonElement);
    }

    protected static JsonObject createCustomType(Object obj) {
        JsonObject custom = new JsonObject();
        custom.add("__custom_type", new JsonPrimitive(obj.getClass().getName()));
        return custom;
    }

    protected static NBTBase restoreCustomType(JsonObject obj) {

        if (obj.has("__custom_type")) {
            final String className = obj.get("__custom_type").getAsString();
            if (className.equals(NBTTagList.class.getName())) {
                final NBTTagList list = new NBTTagList();

                if (obj.has("value")) {
                    obj.getAsJsonArray("value").forEach(element -> list.appendTag(toNbt(element)));
                }

                return list;
            }
            if (className.equals(NBTTagIntArray.class.getName())) return new NBTTagIntArray(new int[0]);
            if (className.equals(NBTTagByteArray.class.getName())) return new NBTTagByteArray(new byte[0]);
            if (className.equals(NBTTagString.class.getName())) return new NBTTagString(obj.get("value").getAsString());
        }

        return null;
    }
}
