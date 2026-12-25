-- Fixed-width versions compare as strings without losing precision.
local published = 0
for i = 1, #ARGV, 3 do
    local player = ARGV[i]
    local version = ARGV[i + 1]
    local member = ARGV[i + 2]
    local previous = redis.call('HGET', KEYS[2], player)
    if previous and string.sub(previous, 1, 19) >= version then
        redis.call('ZADD', KEYS[1], 0, string.sub(previous, 21))
    else
        if previous then
            redis.call('ZREM', KEYS[1], string.sub(previous, 21))
        end
        redis.call('ZADD', KEYS[1], 0, member)
        redis.call('HSET', KEYS[2], player, version .. ':' .. member)
        published = published + 1
    end
end
return published
