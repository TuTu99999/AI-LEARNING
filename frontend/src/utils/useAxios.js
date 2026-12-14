import { useContext, useEffect, useMemo, useRef } from "react";
import LoadingContext from "../context/layout/LoadingContext";
import { createBackendClient } from "./http";
import { DJANGO_BASE_URL } from "./config";

export const baseURL = DJANGO_BASE_URL;

export default function useAxios() {
  const [, setLoading] = useContext(LoadingContext);
  const pending = useRef(0);
  const client = useMemo(() => createBackendClient(), []);
  useEffect(() => {
    const request = client.interceptors.request.use((config) => {
      pending.current += 1;
      setLoading(true);
      return config;
    });
    const finished = () => {
      pending.current = Math.max(0, pending.current - 1);
      setLoading(pending.current > 0);
    };
    const response = client.interceptors.response.use((value) => {
      finished();
      return value;
    }, (error) => {
      finished();
      return Promise.reject(error);
    });
    return () => {
      client.interceptors.request.eject(request);
      client.interceptors.response.eject(response);
      setLoading(false);
    };
  }, [client, setLoading]);
  return client;
}
