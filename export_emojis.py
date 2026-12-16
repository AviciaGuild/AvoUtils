import json
import urllib.request
import ssl

def build_emojis_map(data):
    emojis_map = {}
    used_lower = set()
    name_counts = {}
    animated_count = 0
    duplicate_count = 0

    for emoji in data:
        emoji_id = emoji['id']
        base_name = emoji['name']
        is_animated = emoji.get('animated', False)
        if is_animated:
            animated_count += 1
        ext = 'gif' if is_animated else 'png'
        emoji_url = f"https://cdn.discordapp.com/emojis/{emoji_id}.{ext}?size=32"

        key = base_name.lower()
        count = name_counts.get(key, 0)
        emoji_name = base_name if count == 0 else f"{base_name}~{count}"
        while emoji_name.lower() in used_lower:
            count += 1
            emoji_name = f"{base_name}~{count}"
        if count > 0:
            duplicate_count += 1

        name_counts[key] = count + 1
        used_lower.add(emoji_name.lower())
        emojis_map[emoji_name] = emoji_url

    return emojis_map, animated_count, duplicate_count


def export_emojis(guild_id, bot_token, output_file='src/main/resources/assets/avoutils/custom_emojis.json'):
    url = f"https://discord.com/api/v10/guilds/{guild_id}/emojis"
    req = urllib.request.Request(url)
    req.add_header('Authorization', f'Bot {bot_token}')
    req.add_header('User-Agent', 'DiscordEmojiExporter (1.0)')

    context = ssl._create_unverified_context()

    try:
        print("Fetching emojis from Discord API...")
        with urllib.request.urlopen(req, context=context) as response:
            if response.status == 200:
                data = json.loads(response.read().decode())
                emojis_map, animated_count, duplicate_count = build_emojis_map(data)

                with open(output_file, 'w', encoding='utf-8') as f:
                    json.dump(emojis_map, f, indent=2)

                dup_note = f", {duplicate_count} disambiguated" if duplicate_count else ""
                print(f"Successfully exported {len(emojis_map)} emojis ({animated_count} animated{dup_note}) to {output_file}!")
            else:
                print(f"Failed to fetch emojis. HTTP status code: {response.status}")
    except Exception as e:
        print(f"Error fetching emojis: {e}")

if __name__ == '__main__':
    guild = input("Enter Discord Server ID: ").strip()
    token = input("Enter Discord Bot Token: ").strip()
    if not guild or not token:
        print("Guild ID and Bot Token are required.")
    else:
        export_emojis(guild, token)
