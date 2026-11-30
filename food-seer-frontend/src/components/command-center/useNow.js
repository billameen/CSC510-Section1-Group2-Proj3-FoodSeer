import { useEffect, useState } from 'react';

// The current time, re-rendering every intervalMs. One clock for the whole
// board, so every ticket timer ticks together.
const useNow = (intervalMs = 1000) => {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), intervalMs);
    return () => clearInterval(id);
  }, [intervalMs]);
  return now;
};

export default useNow;
